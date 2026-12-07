package com.upcpocket.app.mcp

import java.time.LocalDate
import kotlinx.serialization.json.*

/** A deliberately small, fail-closed JSON Schema subset for the static tool catalogue. */
internal object SchemaValidation {
    fun validate(definition: ToolDefinition, input: JsonObject): ToolResult<Nothing>? {
        val schema = definition.inputSchema
        if (definition.access == ToolAccess.CURRENT_ACCOUNT && hasIdentityKey(input)) {
            return ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
        }
        val properties = schema["properties"] as? JsonObject ?: return ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
        if (input.keys.any { it !in properties }) return ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
        val required = (schema["required"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        val missing = required.filter { it !in input }
        if (missing.isNotEmpty()) {
            val fields = missing.mapNotNull { definition.requiredInputs[it] }.toSet()
            return if (fields.size == missing.size) ToolResult.NeedInput(fields)
            else ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
        }
        return if (matches(schema, input)) null else ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
    }

    private fun hasIdentityKey(value: JsonElement): Boolean = when (value) {
        is JsonObject -> value.any { (key, child) ->
            key.lowercase().filter(Char::isLetterOrDigit) in setOf(
                "studentid", "studentnumber", "studentno", "account", "accountid", "accountreference",
                "username", "userid", "identity", "password", "cookie", "token", "url",
            ) || hasIdentityKey(child)
        }
        is JsonArray -> value.any(::hasIdentityKey)
        else -> false
    }

    private fun matches(schema: JsonObject, value: JsonElement): Boolean {
        val permitted = setOf("type", "properties", "required", "additionalProperties", "enum", "minimum", "maximum", "minLength", "maxLength", "format", "items", "minItems", "maxItems", "description", "title")
        if (schema.keys.any { it !in permitted }) return false
        val options = schema["enum"] as? JsonArray
        if (options != null && value !in options) return false
        return when ((schema["type"] as? JsonPrimitive)?.contentOrNull) {
            "object" -> {
                val obj = value as? JsonObject ?: return false
                val properties = schema["properties"] as? JsonObject ?: return false
                val required = (schema["required"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
                required.all { it in obj } && obj.all { (key, item) ->
                    val child = properties[key] as? JsonObject
                    child != null && matches(child, item)
                }
            }
            "array" -> {
                val array = value as? JsonArray ?: return false
                val itemSchema = schema["items"] as? JsonObject ?: return false
                val min = (schema["minItems"] as? JsonPrimitive)?.intOrNull ?: 0
                val max = (schema["maxItems"] as? JsonPrimitive)?.intOrNull ?: Int.MAX_VALUE
                array.size in min..max && array.all { matches(itemSchema, it) }
            }
            "string" -> {
                val primitive = value as? JsonPrimitive ?: return false
                if (!primitive.isString) return false
                val s = primitive.content
                val min = (schema["minLength"] as? JsonPrimitive)?.intOrNull ?: 0
                val max = (schema["maxLength"] as? JsonPrimitive)?.intOrNull ?: Int.MAX_VALUE
                val format = (schema["format"] as? JsonPrimitive)?.contentOrNull
                s.length in min..max && when (format) {
                    null -> true
                    "date" -> runCatching { LocalDate.parse(s) }.isSuccess
                    else -> false
                }
            }
            "integer", "number" -> {
                val p = value as? JsonPrimitive ?: return false
                if (p.isString) return false
                val number = p.doubleOrNull ?: return false
                if (!number.isFinite()) return false
                if ((schema["type"] as JsonPrimitive).content == "integer" && p.longOrNull == null) return false
                val min = (schema["minimum"] as? JsonPrimitive)?.doubleOrNull ?: Double.NEGATIVE_INFINITY
                val max = (schema["maximum"] as? JsonPrimitive)?.doubleOrNull ?: Double.POSITIVE_INFINITY
                number in min..max
            }
            "boolean" -> (value as? JsonPrimitive)?.let { !it.isString && it.booleanOrNull != null } == true
            else -> false
        }
    }
}
