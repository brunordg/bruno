package com.codeteam.model

enum class ParamKind { QUERY, PATH, HEADER, COOKIE }

data class RequestParameter(
    val name: String,
    val kind: ParamKind,
    val type: String,
    val required: Boolean,
    val defaultValue: String? = null,
    val description: String? = null,
    /** Sample value taken from the code (an enum constant or @Parameter(example)). */
    val example: String? = null
)

data class ValidationConstraints(
    val required: Boolean = false,
    val minSize: Int? = null,
    val maxSize: Int? = null,
    val min: Long? = null,
    val max: Long? = null,
    val email: Boolean = false,
    val pattern: String? = null,
    val past: Boolean = false,
    val future: Boolean = false,
    val positive: Boolean = false
)

data class RequestBodyField(
    val name: String,
    val type: String,
    val isEnum: Boolean = false,
    val enumConstants: List<String> = emptyList(),
    val constraints: ValidationConstraints = ValidationConstraints(),
    val isCollection: Boolean = false,
    val nestedFields: List<RequestBodyField> = emptyList(),
    val example: String? = null,
    val description: String? = null,
    /** Element type of a collection; [type] is the declared one. */
    val elementType: String? = null
)

enum class BodyKind { NONE, JSON, MULTIPART }

data class MultipartPart(
    val name: String,
    val isFile: Boolean,
    val type: String,
    val required: Boolean = true
)

data class Endpoint(
    val httpMethod: String,
    val path: String,
    val handlerName: String,
    val hasRequestBody: Boolean,
    val controllerName: String = "",
    val controllerQualifiedName: String = "",
    val tag: String? = null,
    val summary: String? = null,
    val description: String? = null,
    val bodyKind: BodyKind = BodyKind.NONE,
    val requestBodyFields: List<RequestBodyField> = emptyList(),
    val multipartParts: List<MultipartPart> = emptyList(),
    val pathVariables: List<RequestParameter> = emptyList(),
    val queryParams: List<RequestParameter> = emptyList(),
    val headerParams: List<RequestParameter> = emptyList(),
    val cookieParams: List<RequestParameter> = emptyList(),
    val successStatus: Int? = null,
    /** Set when the whole body is not an object of fields: a list, a map or a single value. */
    val rootBody: RequestBodyField? = null,
    /** Context/servlet path: goes into the URL, not into file or folder names. */
    val basePath: String = "",
    /** Where the project says it listens locally, when not on the default port. */
    val localBaseUrl: String? = null,
    /** Placeholders with no value in the project, left as `{{variables}}` to fill in. */
    val variables: List<String> = emptyList()
)
