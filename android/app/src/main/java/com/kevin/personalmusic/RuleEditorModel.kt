package com.kevin.personalmusic

import org.json.JSONArray
import org.json.JSONObject
internal sealed interface RuleEditorEntry

internal data class RuleEditorGroup(
    var logic: String = "and",
    val entries: MutableList<RuleEditorEntry> = mutableListOf(),
) : RuleEditorEntry

internal data class RuleEditorCondition(
    var field: String = "artist",
    var operator: String = "contains",
    var rawValue: String = "",
    var exclude: Boolean = false,
) : RuleEditorEntry

internal data class RuleEditorDraft(
    val root: RuleEditorGroup = RuleEditorGroup(),
    var limit: String = "500",
    var sortField: String = "",
    var sortDirection: String = "asc",
)

internal object RuleEditorPolicy {
    val fields = linkedMapOf(
        "title" to "Title", "artist" to "Artist", "album" to "Album", "genre" to "Genre",
        "custom_tags" to "Personal tags", "duration_seconds" to "Duration (seconds)",
        "added_at" to "Date added", "play_count" to "Play count", "skip_count" to "Skip count",
        "last_played_at" to "Last played", "favorite" to "Favorite", "playlist_ids" to "Playlist membership",
    )
    private val numericFields = setOf("duration_seconds", "play_count", "skip_count")
    private val dateFields = setOf("added_at", "last_played_at")
    private val listFields = setOf("custom_tags", "playlist_ids")
    private val allOperators = linkedMapOf(
        "eq" to "is", "neq" to "is not", "contains" to "contains", "not_contains" to "does not contain",
        "gt" to "greater than", "gte" to "at least", "lt" to "less than", "lte" to "at most",
        "in" to "is one of", "not_in" to "is not one of", "older_than_days" to "more than N days ago",
    )

    fun operators(field: String): List<String> = when {
        field == "favorite" -> listOf("eq", "neq")
        field in numericFields -> listOf("eq", "neq", "gt", "gte", "lt", "lte")
        field in dateFields -> listOf("eq", "neq", "gt", "gte", "lt", "lte", "older_than_days", "contains", "not_contains", "in", "not_in")
        field in listFields -> listOf("contains", "not_contains", "eq", "neq")
        field in fields -> listOf("contains", "not_contains", "eq", "neq", "gt", "gte", "lt", "lte", "in", "not_in")
        else -> emptyList()
    }

    fun operatorLabel(operator: String): String = allOperators[operator] ?: operator

    fun valueIsList(field: String, operator: String): Boolean =
        operator == "in" || operator == "not_in" || field in listFields && (operator == "eq" || operator == "neq")

    fun parseValue(field: String, operator: String, raw: String): Any {
        require(field in fields) { "Choose a supported property." }
        require(operator in operators(field)) { "Choose a comparison supported by this property." }
        val value = raw.trim()
        if (operator == "older_than_days") {
            val days = value.toIntOrNull()
            require(days != null && days in 1..36500) { "Enter between 1 and 36500 days." }
            return days
        }
        if (field in numericFields) {
            require(value.isNotEmpty()) { "Enter a number." }
            return value.toLongOrNull() ?: value.toDoubleOrNull()?.takeIf(Double::isFinite)
                ?: throw IllegalArgumentException("Enter a valid number.")
        }
        if (field == "favorite") {
            require(value.equals("true", true) || value.equals("false", true)) { "Choose true or false." }
            return value.equals("true", true)
        }
        if (valueIsList(field, operator)) {
            val parsed = runCatching { JSONArray(value) }.getOrNull()
                ?: throw IllegalArgumentException("Enter a JSON list of text values, for example [\"Jazz\",\"Rock\"].")
            val values = (0 until parsed.length()).map { index ->
                parsed.opt(index) as? String ?: throw IllegalArgumentException("Every list value must be text.")
            }
            return JSONArray(values)
        }
        require(value.isNotEmpty() || operator == "eq" || operator == "neq") { "Enter a comparison value." }
        return value
    }

    fun fromJson(ruleSet: JSONObject): RuleEditorDraft {
        val root = parseGroup(ruleSet, 0, intArrayOf(0))
        val sort = ruleSet.optJSONObject("sort") ?: JSONObject()
        val limit = ruleSet.optInt("limit", 500).coerceIn(1, 5000)
        return RuleEditorDraft(root, limit.toString(), sort.optString("field"), sort.optString("direction", "asc"))
    }

    fun toJson(draft: RuleEditorDraft): JSONObject {
        val limit = draft.limit.trim().toIntOrNull()
        require(limit != null && limit in 1..5000) { "Maximum tracks must be between 1 and 5000." }
        val count = intArrayOf(0)
        val result = groupJson(draft.root, 0, count).put("limit", limit)
        if (draft.sortField.isNotBlank()) {
            require(draft.sortField in fields && draft.sortDirection in setOf("asc", "desc")) { "Choose a valid sort property and direction." }
            result.put("sort", JSONObject().put("field", draft.sortField).put("direction", draft.sortDirection))
        }
        return result
    }

    private fun parseGroup(group: JSONObject, depth: Int, count: IntArray): RuleEditorGroup {
        require(depth <= 6) { "Rule groups may be nested at most 6 levels." }
        val logic = group.optString("logic", "and")
        require(logic in setOf("and", "or")) { "This saved rule group has an unsupported match mode." }
        val rows = group.optJSONArray("rules")
            ?: throw IllegalArgumentException("This saved rule group is missing its conditions.")
        val result = RuleEditorGroup(logic)
        repeat(rows.length()) { index ->
            count[0] += 1
            require(count[0] <= 100) { "A rule set may have at most 100 conditions and groups." }
            val row = rows.optJSONObject(index)
                ?: throw IllegalArgumentException("This saved rule set contains an invalid entry.")
            if (row.has("rules")) result.entries += parseGroup(row, depth + 1, count)
            else {
                val field = row.optString("field")
                val operator = row.optString("operator")
                require(field in fields && operator in operators(field)) { "This saved rule uses a comparison that this editor cannot safely change." }
                val value = row.opt("value")
                val raw = when (value) {
                    null, JSONObject.NULL -> ""
                    is JSONArray -> value.toString()
                    else -> value.toString()
                }
                result.entries += RuleEditorCondition(field, operator, raw, row.optBoolean("exclude"))
            }
        }
        return result
    }

    private fun groupJson(group: RuleEditorGroup, depth: Int, count: IntArray): JSONObject {
        require(depth <= 6) { "Rule groups may be nested at most 6 levels." }
        require(group.logic in setOf("and", "or")) { "Choose whether this group matches all or any conditions." }
        val rows = JSONArray()
        group.entries.forEach { entry ->
            count[0] += 1
            require(count[0] <= 100) { "A rule set may have at most 100 conditions and groups." }
            rows.put(when (entry) {
                is RuleEditorGroup -> groupJson(entry, depth + 1, count)
                is RuleEditorCondition -> JSONObject()
                    .put("field", entry.field)
                    .put("operator", entry.operator)
                    .put("value", parseValue(entry.field, entry.operator, entry.rawValue))
                    .put("exclude", entry.exclude)
            })
        }
        return JSONObject().put("logic", group.logic).put("rules", rows)
    }
}
