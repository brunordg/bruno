package com.codeteam.scanner

import com.codeteam.model.*
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleUtilCore
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.project.Project
import com.intellij.psi.*
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.AnnotatedElementsSearch
import com.intellij.psi.util.InheritanceUtil
import com.intellij.psi.util.TypeConversionUtil
import java.util.concurrent.Callable

class ControllerScanner {

    fun scan(project: Project): List<Endpoint> {
        // Waits for indexing: annotation search fails with IndexNotReadyException before it.
        return ReadAction.nonBlocking(Callable {
            val projectScope = GlobalSearchScope.projectScope(project)
            val libraryScope = GlobalSearchScope.allScope(project)
            val restControllerClass = JavaPsiFacade.getInstance(project)
                .findClass(REST_CONTROLLER_FQN, libraryScope)
                ?: return@Callable emptyList<Endpoint>()

            val configs = mutableMapOf<Module?, SpringConfig>()
            AnnotatedElementsSearch.searchPsiClasses(restControllerClass, projectScope)
                .findAll()
                .flatMap { psiClass ->
                    ProgressManager.checkCanceled()
                    val module = ModuleUtilCore.findModuleForPsiElement(psiClass)
                    extractEndpoints(psiClass, configs.getOrPut(module) { SpringConfig.load(project, module) })
                }
                .distinctBy { "${it.httpMethod} ${it.path}" }
                .sortedWith(compareBy<Endpoint> { it.path }.thenBy { it.httpMethod })
        }).inSmartMode(project).executeSynchronously()
    }

    /**
     * A handler as Spring sees it: the method of the controller plus the methods it
     * overrides, whose annotations it inherits.
     */
    private class Handler(val controller: PsiClass, val method: PsiMethod, val chain: List<PsiMethod>) {
        private val substitutor = method.containingClass?.takeIf { it != controller }
            ?.let { TypeConversionUtil.getSuperClassSubstitutor(it, controller, PsiSubstitutor.EMPTY) }
            ?: PsiSubstitutor.EMPTY

        val params: List<Param> = method.parameterList.parameters.mapIndexed { index, parameter ->
            Param(
                parameter.name,
                substitutor.substitute(parameter.type) ?: parameter.type,
                chain.mapNotNull { it.parameterList.parameters.getOrNull(index) }
            )
        }

        fun annotation(fqn: String): PsiAnnotation? = chain.firstNotNullOfOrNull { it.modifierList.findAnnotation(fqn) }
    }

    private class Param(val name: String, val type: PsiType, private val declarations: List<PsiParameter>) {
        fun annotation(fqn: String): PsiAnnotation? =
            declarations.firstNotNullOfOrNull { it.modifierList?.findAnnotation(fqn) }
    }

    private fun handlers(psiClass: PsiClass): List<Handler> {
        val methods = psiClass.allMethods.filter {
            !it.isConstructor && !it.hasModifierProperty(PsiModifier.STATIC) &&
                it.containingClass?.qualifiedName != "java.lang.Object"
        }
        val chains = methods.associateWith { method ->
            val chain = linkedSetOf(method)
            val queue = ArrayDeque(listOf(method))
            while (queue.isNotEmpty()) {
                queue.removeFirst().findSuperMethods().forEach { if (chain.add(it)) queue.add(it) }
            }
            chain.toList()
        }
        val overridden = chains.values.flatMapTo(mutableSetOf()) { it.drop(1) }
        return methods.filterNot { it in overridden }.map { Handler(psiClass, it, chains.getValue(it)) }
    }

    /** The class and every type it inherits from, nearest first. */
    private fun hierarchy(psiClass: PsiClass): List<PsiClass> {
        val result = linkedSetOf(psiClass)
        val queue = ArrayDeque(listOf(psiClass))
        while (queue.isNotEmpty()) {
            queue.removeFirst().supers.forEach { if (result.add(it)) queue.add(it) }
        }
        return result.toList()
    }

    private fun extractEndpoints(psiClass: PsiClass, config: SpringConfig): List<Endpoint> {
        val types = hierarchy(psiClass)
        fun classAnnotation(fqn: String) = types.firstNotNullOfOrNull { it.modifierList?.findAnnotation(fqn) }
        val classMapping = classAnnotation(REQUEST_MAPPING_FQN)

        return handlers(psiClass).mapNotNull { handler ->
            val (verb, mapping) = handler.chain.firstNotNullOfOrNull { methodMapping(it) } ?: return@mapNotNull null
            val unresolved = mutableSetOf<String>()
            val methodPath = config.resolve(firstPathValue(mapping), unresolved)
            val classPath = config.resolve(classMapping?.let { firstPathValue(it) }.orEmpty(), unresolved)
            val normalized = normalizePath(classPath, methodPath)
            // Spring 6 no longer matches "/users/" against "/users", so keep the slash.
            val fullPath = if (methodPath.endsWith("/") && !normalized.endsWith("/")) "$normalized/" else normalized
            val basePath = config.basePath(unresolved)

            val bodyParam = handler.params.firstOrNull { it.annotation(REQUEST_BODY_FQN) != null }
            val (bodyFields, rootBody) = bodyParam?.let { requestBody(it) } ?: (emptyList<RequestBodyField>() to null)
            val multipartParts = handler.params.mapNotNull { toMultipartPart(it) }
            val hasRequestBody = bodyParam != null || multipartParts.isNotEmpty()
            val bodyKind = when {
                multipartParts.isNotEmpty() -> BodyKind.MULTIPART
                hasRequestBody -> BodyKind.JSON
                else -> BodyKind.NONE
            }
            fun params(fqn: String, kind: ParamKind) =
                handler.params.mapNotNull { requestParameter(it, fqn, kind, config, unresolved) }

            val pathVariables = params(PATH_VARIABLE_FQN, ParamKind.PATH)
            // An explicit @RequestParam wins over the mapping condition and the paging param of the same name.
            val queryParams = (params(REQUEST_PARAM_FQN, ParamKind.QUERY) + conditionParams(mapping) + pageableParams(handler))
                .distinctBy { it.name }
            val headerParams = params(REQUEST_HEADER_FQN, ParamKind.HEADER)
            val cookieParams = params(COOKIE_VALUE_FQN, ParamKind.COOKIE)
            val operation = handler.annotation(OPERATION_FQN)
            // Handler @Tag wins; a blank name counts as absent so the class tag applies.
            val tag = handler.annotation(TAG_FQN)?.attributeText("name")
                ?: classAnnotation(TAG_FQN)?.attributeText("name")
            Endpoint(
                httpMethod = verb,
                path = fullPath,
                handlerName = handler.method.name,
                hasRequestBody = hasRequestBody,
                controllerName = psiClass.name.orEmpty(),
                controllerQualifiedName = psiClass.qualifiedName.orEmpty(),
                tag = tag,
                summary = operation?.attributeText("summary"),
                description = operation?.attributeText("description"),
                bodyKind = bodyKind,
                requestBodyFields = bodyFields,
                multipartParts = multipartParts,
                pathVariables = pathVariables,
                queryParams = queryParams,
                headerParams = headerParams,
                cookieParams = cookieParams,
                successStatus = handler.annotation(RESPONSE_STATUS_FQN)?.statusCode(),
                rootBody = rootBody,
                basePath = basePath,
                localBaseUrl = config.localBaseUrl(),
                variables = unresolved.toList()
            )
        }
    }

    private fun toMultipartPart(param: Param): MultipartPart? {
        val requestPart = param.annotation(REQUEST_PART_FQN)
        val isFile = isMultipartFile(param.type)
        if (requestPart == null && !isFile) return null

        val annotation = requestPart ?: param.annotation(REQUEST_PARAM_FQN)
        val declaredName = annotation?.attributeText("value") ?: annotation?.attributeText("name")
        return MultipartPart(
            name = declaredName ?: param.name,
            isFile = isFile,
            type = param.type.presentableText,
            required = annotation?.constant("required") as? Boolean ?: true
        )
    }

    private fun isMultipartFile(type: PsiType): Boolean =
        isMultipartFileType(type) || isMultipartFileType(collectionElementType(type))

    private fun isMultipartFileType(type: PsiType?): Boolean {
        val resolved = (type as? PsiClassType)?.resolve() ?: return false
        return resolved.qualifiedName == MULTIPART_FILE_FQN
    }

    private fun requestParameter(
        param: Param,
        annotationFqn: String,
        kind: ParamKind,
        config: SpringConfig,
        unresolved: MutableSet<String>
    ): RequestParameter? {
        val annotation = param.annotation(annotationFqn) ?: return null
        val type = unwrapOptional(param.type)
        val typeClass = (type as? PsiClassType)?.resolve()
        // Files travel as multipart parts; a Map receives "all the others" and names none.
        if (isMultipartFile(type) || InheritanceUtil.isInheritor(typeClass, "java.util.Map")) return null

        fun resolved(attribute: String) =
            annotation.attributeText(attribute)?.let { config.resolve(it, unresolved) }
        val name = resolved("value") ?: resolved("name") ?: param.name
        val defaultValue = resolved("defaultValue")?.takeIf { it != NO_DEFAULT }
        val required = annotation.constant("required") as? Boolean ?: (defaultValue == null)
        val elementClass = (collectionElementType(type) as? PsiClassType)?.resolve() ?: typeClass
        val documented = param.annotation(PARAMETER_FQN)
        return RequestParameter(
            name = name,
            kind = kind,
            type = param.type.presentableText,
            required = required,
            defaultValue = defaultValue,
            description = documented?.attributeText("description"),
            example = documented?.attributeText("example") ?: enumConstants(elementClass).firstOrNull()
        )
    }

    // @GetMapping(params = "type=full") only matches requests that send type=full.
    private fun conditionParams(mapping: PsiAnnotation): List<RequestParameter> = mapping.strings("params")
        .filterNot { it.startsWith("!") || "!=" in it }
        .map {
            RequestParameter(
                it.substringBefore('='), ParamKind.QUERY, "String",
                required = true, defaultValue = it.substringAfter('=', "")
            )
        }

    // Spring Data binds Pageable from the query string without any @RequestParam.
    private fun pageableParams(handler: Handler): List<RequestParameter> {
        val pageable = handler.params.firstOrNull {
            (it.type as? PsiClassType)?.resolve()?.qualifiedName in PAGEABLE_FQNS
        } ?: return emptyList()

        val declaredSize = (pageable.annotation(PAGEABLE_DEFAULT_FQN)?.constant("size") as? Number)
            ?.toInt()?.takeIf { it > 0 }
        val size = declaredSize ?: DEFAULT_PAGE_SIZE

        return listOf(
            RequestParameter("page", ParamKind.QUERY, "int", required = true, defaultValue = "0"),
            RequestParameter("size", ParamKind.QUERY, "int", required = true, defaultValue = "$size"),
            // Empty value: the valid sort properties depend on the entity.
            RequestParameter("sort", ParamKind.QUERY, "String", required = false, defaultValue = "")
        )
    }

    private fun unwrapOptional(type: PsiType): PsiType {
        val classType = type as? PsiClassType ?: return type
        if (classType.resolve()?.qualifiedName != "java.util.Optional") return type
        return classType.parameters.firstOrNull() ?: type
    }

    private fun enumConstants(psiClass: PsiClass?): List<String> =
        if (psiClass?.isEnum != true) emptyList()
        else psiClass.fields.filterIsInstance<PsiEnumConstant>().map { it.name }

    /** Fields of an object body, or the shape of a body that is a list, a map or a single value. */
    private fun requestBody(param: Param): Pair<List<RequestBodyField>, RequestBodyField?> {
        val type = unwrapOptional(param.type)
        val elementType = collectionElementType(type)
        val elementClass = ((elementType ?: type) as? PsiClassType)?.resolve()
        val fields = if (elementClass != null && isRecursableType(elementClass)) {
            extractFields(elementClass, depth = 0, ancestry = emptySet())
        } else {
            emptyList()
        }
        val isObject = elementType == null &&
            (type !is PsiPrimitiveType && elementClass == null ||
                elementClass != null && isRecursableType(elementClass) ||
                elementClass?.qualifiedName == "java.lang.Object")
        if (isObject) return fields to null

        val constants = enumConstants(elementClass)
        return emptyList<RequestBodyField>() to RequestBodyField(
            name = param.name,
            type = type.presentableText,
            isEnum = constants.isNotEmpty(),
            enumConstants = constants,
            isCollection = elementType != null,
            nestedFields = fields,
            elementType = elementType?.presentableText
        )
    }

    private fun extractFields(psiClass: PsiClass, depth: Int, ancestry: Set<String>): List<RequestBodyField> {
        return psiClass.allFields
            .filterNot { it.hasModifierProperty("static") || it.hasModifierProperty("transient") }
            .filterNot { it.isJacksonExcluded() }
            .mapNotNull { field -> field.toRequestBodyField(depth, ancestry) }
            .distinctBy { it.name }
            .sortedBy { it.name }
    }

    // Jackson can declare a property's name or ignore it on any of its accessors
    // (the field, the getter, a constructor parameter, or a record component), so
    // collect every owner that could carry a Jackson annotation for this field.
    private fun PsiField.jacksonAccessors(): List<PsiModifierListOwner> {
        val owners = mutableListOf<PsiModifierListOwner>(this)
        val owner = containingClass ?: return owners
        val capitalized = name.replaceFirstChar { it.uppercaseChar() }
        owner.findMethodsByName("get$capitalized", true).forEach { owners.add(it) }
        owner.findMethodsByName("is$capitalized", true).forEach { owners.add(it) }
        owner.findMethodsByName(name, true).forEach { owners.add(it) } // record accessor
        owner.constructors.forEach { ctor ->
            ctor.parameterList.parameters.firstOrNull { it.name == name }?.let { owners.add(it) }
        }
        if (owner.isRecord) {
            owner.recordComponents.firstOrNull { it.name == name }?.let { owners.add(it) }
        }
        return owners
    }

    private fun PsiField.jacksonProperty(): PsiAnnotation? =
        jacksonAccessors().firstNotNullOfOrNull { it.modifierList?.findAnnotation(JSON_PROPERTY_FQN) }

    // Finds an annotation (e.g. @Schema) wherever it may sit for this property:
    // the field, its getter, a constructor parameter, or a record component.
    private fun PsiField.findPropertyAnnotation(fqn: String): PsiAnnotation? =
        jacksonAccessors().firstNotNullOfOrNull { it.modifierList?.findAnnotation(fqn) }

    private fun PsiAnnotation.attributeText(name: String): String? =
        strings(name).firstOrNull()

    /** Value of a compile-time constant, so `Paths.ROOT + "/x"` reads as its result. */
    private fun PsiElement.evaluate(): Any? =
        JavaPsiFacade.getInstance(project).constantEvaluationHelper.computeConstantExpression(this)

    private fun PsiAnnotation.constant(name: String): Any? = findDeclaredAttributeValue(name)?.evaluate()

    /** A String or String[] attribute. */
    private fun PsiAnnotation.strings(name: String): List<String> {
        val value = findDeclaredAttributeValue(name) ?: return emptyList()
        val values = (value as? PsiArrayInitializerMemberValue)?.initializers?.toList() ?: listOf(value)
        return values.map { it.evaluate() as? String ?: trimQuotes(it.text) }.filter { it.isNotBlank() }
    }

    // Spring is not on the plugin classpath and compiled enum constants expose no arguments, hence the name map.
    private fun PsiAnnotation.statusCode(): Int? {
        val text = (findDeclaredAttributeValue("value") ?: findDeclaredAttributeValue("code"))?.text ?: return null
        return text.toIntOrNull() ?: HTTP_STATUS_CODES[text.substringAfterLast('.')]
    }

    private fun PsiField.resolvedJsonName(): String {
        return jacksonProperty()?.attributeText("value") ?: name.trim()
    }

    private fun PsiField.isJacksonExcluded(): Boolean {
        val accessors = jacksonAccessors()
        if (accessors.any { it.hasAnnotation(JSON_IGNORE_FQN) }) return true
        val access = accessors.firstNotNullOfOrNull {
            it.modifierList?.findAnnotation(JSON_PROPERTY_FQN)?.findDeclaredAttributeValue("access")?.text
        }
        return access?.contains("READ_ONLY") == true
    }

    private fun PsiField.toRequestBodyField(depth: Int, ancestry: Set<String>): RequestBodyField? {
        val fieldName = resolvedJsonName()
        if (fieldName.isBlank()) return null

        val elementType = collectionElementType(type)
        val isCollection = elementType != null
        val effectiveType = elementType ?: type

        val fieldClass = (effectiveType as? PsiClassType)?.resolve()
        val isEnum = fieldClass?.isEnum == true
        val enumConstants = enumConstants(fieldClass)

        val nestedFields = if (fieldClass != null && !isEnum && depth < MAX_NESTING_DEPTH &&
            isRecursableType(fieldClass) && fieldClass.qualifiedName !in ancestry
        ) {
            extractFields(fieldClass, depth + 1, ancestry + fieldClass.qualifiedName.orEmpty())
        } else {
            emptyList()
        }

        val schema = findPropertyAnnotation(SCHEMA_FQN)
        return RequestBodyField(
            name = fieldName,
            type = type.presentableText,
            isEnum = isEnum,
            enumConstants = enumConstants,
            constraints = extractConstraints(),
            isCollection = isCollection,
            nestedFields = nestedFields,
            example = schema?.attributeText("example"),
            description = schema?.attributeText("description"),
            elementType = elementType?.presentableText
        )
    }

    private fun collectionElementType(type: PsiType): PsiType? {
        if (type is PsiArrayType) return type.componentType
        val classType = type as? PsiClassType ?: return null
        val psiClass = classType.resolve() ?: return null
        if (!InheritanceUtil.isInheritor(psiClass, "java.util.Collection")) return null
        val element = classType.parameters.firstOrNull()
        return if (element is PsiWildcardType) element.extendsBound else element
    }

    private fun isRecursableType(psiClass: PsiClass): Boolean {
        if (psiClass.isEnum || psiClass.isInterface || psiClass.isAnnotationType) return false
        val qualifiedName = psiClass.qualifiedName ?: return false
        return JDK_PACKAGE_PREFIXES.none { qualifiedName.startsWith(it) }
    }

    private fun PsiField.extractConstraints(): ValidationConstraints {
        val required = hasAnyAnnotation(NOT_NULL_ANNOTATIONS) ||
            hasAnyAnnotation(NOT_BLANK_ANNOTATIONS) ||
            hasAnyAnnotation(NOT_EMPTY_ANNOTATIONS)
        val sizeAnnotation = findAnyAnnotation(SIZE_ANNOTATIONS)
        val minSize = (sizeAnnotation?.constant("min") as? Number)?.toInt()
        val maxSize = (sizeAnnotation?.constant("max") as? Number)?.toInt()
        val min = (findAnyAnnotation(MIN_ANNOTATIONS)?.constant("value") as? Number)?.toLong()
        val max = (findAnyAnnotation(MAX_ANNOTATIONS)?.constant("value") as? Number)?.toLong()
        val email = hasAnyAnnotation(EMAIL_ANNOTATIONS)
        val pattern = findAnyAnnotation(PATTERN_ANNOTATIONS)?.attributeText("regexp")
        return ValidationConstraints(
            required = required,
            minSize = minSize,
            maxSize = maxSize,
            min = min,
            max = max,
            email = email,
            pattern = pattern,
            past = hasAnyAnnotation(PAST_ANNOTATIONS),
            future = hasAnyAnnotation(FUTURE_ANNOTATIONS),
            positive = hasAnyAnnotation(POSITIVE_ANNOTATIONS)
        )
    }

    private fun PsiModifierListOwner.hasAnyAnnotation(fqns: List<String>): Boolean =
        fqns.any { hasAnnotation(it) }

    private fun PsiModifierListOwner.findAnyAnnotation(fqns: List<String>): PsiAnnotation? =
        fqns.firstNotNullOfOrNull { modifierList?.findAnnotation(it) }

    private fun methodMapping(method: PsiMethod): Pair<String, PsiAnnotation>? {
        for ((annotationFqn, verb) in VERB_MAPPINGS) {
            val annotation = method.modifierList.findAnnotation(annotationFqn) ?: continue
            return verb to annotation
        }

        val requestMapping = method.modifierList.findAnnotation(REQUEST_MAPPING_FQN) ?: return null
        val methodAttr = requestMapping.findDeclaredAttributeValue("method")?.text.orEmpty()
        val verb = VERB_MAPPINGS.values.firstOrNull { it in methodAttr } ?: "GET"
        return verb to requestMapping
    }

    private fun firstPathValue(annotation: PsiAnnotation): String =
        (annotation.strings("value").firstOrNull() ?: annotation.strings("path").firstOrNull()).orEmpty()

    internal fun trimQuotes(text: String): String = text.trim().trim('"')

    internal fun normalizePath(classPath: String, methodPath: String): String {
        val left = classPath.trim().trim('/')
        val right = methodPath.trim().trim('/')
        val joined = listOf(left, right).filter { it.isNotBlank() }.joinToString("/")
        return "/$joined".replace("//", "/")
    }

    companion object {
        private const val REQUEST_MAPPING_FQN = "org.springframework.web.bind.annotation.RequestMapping"
        private val VERB_MAPPINGS = listOf("GET", "POST", "PUT", "DELETE", "PATCH").associateBy {
            "org.springframework.web.bind.annotation.${it.lowercase().replaceFirstChar(Char::uppercase)}Mapping"
        }
        // ValueConstants.DEFAULT_NONE, what Spring reads when no defaultValue is declared.
        private const val NO_DEFAULT = "\n\t\t\n\t\t\n\uE000\uE001\uE002\n\t\t\t\t\n"
        private const val REST_CONTROLLER_FQN = "org.springframework.web.bind.annotation.RestController"
        private const val REQUEST_BODY_FQN = "org.springframework.web.bind.annotation.RequestBody"
        private const val PATH_VARIABLE_FQN = "org.springframework.web.bind.annotation.PathVariable"
        private const val REQUEST_PARAM_FQN = "org.springframework.web.bind.annotation.RequestParam"
        private const val REQUEST_HEADER_FQN = "org.springframework.web.bind.annotation.RequestHeader"
        private const val COOKIE_VALUE_FQN = "org.springframework.web.bind.annotation.CookieValue"
        private const val REQUEST_PART_FQN = "org.springframework.web.bind.annotation.RequestPart"
        private const val MULTIPART_FILE_FQN = "org.springframework.web.multipart.MultipartFile"
        private const val JSON_PROPERTY_FQN = "com.fasterxml.jackson.annotation.JsonProperty"
        private const val JSON_IGNORE_FQN = "com.fasterxml.jackson.annotation.JsonIgnore"
        private const val OPERATION_FQN = "io.swagger.v3.oas.annotations.Operation"
        private const val SCHEMA_FQN = "io.swagger.v3.oas.annotations.media.Schema"
        private const val TAG_FQN = "io.swagger.v3.oas.annotations.tags.Tag"
        private const val PARAMETER_FQN = "io.swagger.v3.oas.annotations.Parameter"
        private const val RESPONSE_STATUS_FQN = "org.springframework.web.bind.annotation.ResponseStatus"
        private const val PAGEABLE_DEFAULT_FQN = "org.springframework.data.web.PageableDefault"
        private val PAGEABLE_FQNS = setOf(
            "org.springframework.data.domain.Pageable",
            "org.springframework.data.domain.PageRequest"
        )
        private const val DEFAULT_PAGE_SIZE = 20
        private const val MAX_NESTING_DEPTH = 5
        private val JDK_PACKAGE_PREFIXES = listOf(
            "java.", "javax.", "jakarta.", "kotlin.", "org.springframework."
        )

        private val HTTP_STATUS_CODES = mapOf(
            "CONTINUE" to 100, "SWITCHING_PROTOCOLS" to 101, "PROCESSING" to 102, "EARLY_HINTS" to 103,
            "OK" to 200, "CREATED" to 201, "ACCEPTED" to 202, "NON_AUTHORITATIVE_INFORMATION" to 203, "NO_CONTENT" to 204, "RESET_CONTENT" to 205, "PARTIAL_CONTENT" to 206, "MULTI_STATUS" to 207, "ALREADY_REPORTED" to 208, "IM_USED" to 226,
            "MULTIPLE_CHOICES" to 300, "MOVED_PERMANENTLY" to 301, "FOUND" to 302, "SEE_OTHER" to 303, "NOT_MODIFIED" to 304, "TEMPORARY_REDIRECT" to 307, "PERMANENT_REDIRECT" to 308,
            "BAD_REQUEST" to 400, "UNAUTHORIZED" to 401, "PAYMENT_REQUIRED" to 402, "FORBIDDEN" to 403, "NOT_FOUND" to 404, "METHOD_NOT_ALLOWED" to 405, "NOT_ACCEPTABLE" to 406, "PROXY_AUTHENTICATION_REQUIRED" to 407, "REQUEST_TIMEOUT" to 408, "CONFLICT" to 409, "GONE" to 410, "LENGTH_REQUIRED" to 411, "PRECONDITION_FAILED" to 412, "PAYLOAD_TOO_LARGE" to 413, "CONTENT_TOO_LARGE" to 413, "URI_TOO_LONG" to 414, "UNSUPPORTED_MEDIA_TYPE" to 415, "REQUESTED_RANGE_NOT_SATISFIABLE" to 416, "EXPECTATION_FAILED" to 417, "I_AM_A_TEAPOT" to 418, "UNPROCESSABLE_ENTITY" to 422, "UNPROCESSABLE_CONTENT" to 422, "LOCKED" to 423, "FAILED_DEPENDENCY" to 424, "TOO_EARLY" to 425, "UPGRADE_REQUIRED" to 426, "PRECONDITION_REQUIRED" to 428, "TOO_MANY_REQUESTS" to 429, "REQUEST_HEADER_FIELDS_TOO_LARGE" to 431, "UNAVAILABLE_FOR_LEGAL_REASONS" to 451,
            "INTERNAL_SERVER_ERROR" to 500, "NOT_IMPLEMENTED" to 501, "BAD_GATEWAY" to 502, "SERVICE_UNAVAILABLE" to 503, "GATEWAY_TIMEOUT" to 504, "HTTP_VERSION_NOT_SUPPORTED" to 505, "VARIANT_ALSO_NEGOTIATES" to 506, "INSUFFICIENT_STORAGE" to 507, "LOOP_DETECTED" to 508, "BANDWIDTH_LIMIT_EXCEEDED" to 509, "NOT_EXTENDED" to 510, "NETWORK_AUTHENTICATION_REQUIRED" to 511,
        )

        private val NOT_NULL_ANNOTATIONS = listOf(
            "jakarta.validation.constraints.NotNull",
            "javax.validation.constraints.NotNull"
        )
        private val NOT_BLANK_ANNOTATIONS = listOf(
            "jakarta.validation.constraints.NotBlank",
            "javax.validation.constraints.NotBlank"
        )
        private val NOT_EMPTY_ANNOTATIONS = listOf(
            "jakarta.validation.constraints.NotEmpty",
            "javax.validation.constraints.NotEmpty"
        )
        private val SIZE_ANNOTATIONS = listOf(
            "jakarta.validation.constraints.Size",
            "javax.validation.constraints.Size"
        )
        private val MIN_ANNOTATIONS = listOf(
            "jakarta.validation.constraints.Min",
            "javax.validation.constraints.Min"
        )
        private val MAX_ANNOTATIONS = listOf(
            "jakarta.validation.constraints.Max",
            "javax.validation.constraints.Max"
        )
        private val PAST_ANNOTATIONS = listOf(
            "jakarta.validation.constraints.Past",
            "jakarta.validation.constraints.PastOrPresent",
            "javax.validation.constraints.Past",
            "javax.validation.constraints.PastOrPresent"
        )
        private val FUTURE_ANNOTATIONS = listOf(
            "jakarta.validation.constraints.Future",
            "jakarta.validation.constraints.FutureOrPresent",
            "javax.validation.constraints.Future",
            "javax.validation.constraints.FutureOrPresent"
        )
        private val POSITIVE_ANNOTATIONS = listOf(
            "jakarta.validation.constraints.Positive",
            "javax.validation.constraints.Positive"
        )
        private val EMAIL_ANNOTATIONS = listOf(
            "jakarta.validation.constraints.Email",
            "javax.validation.constraints.Email"
        )
        private val PATTERN_ANNOTATIONS = listOf(
            "jakarta.validation.constraints.Pattern",
            "javax.validation.constraints.Pattern"
        )
    }
}
