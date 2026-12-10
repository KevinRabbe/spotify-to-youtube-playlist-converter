package com.kevin.personalmusic

import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONObject

/** Native editor for the same recursive AND/OR rule tree used by the server and website. */
internal class NativeSmartRuleEditorDialog(
    private val context: Context,
    private val playlists: List<MusicPlaylist>,
    initialName: String,
    initialRules: JSONObject,
    private val titleOverride: String? = null,
    private val requireName: Boolean = true,
    private val onSave: (String, JSONObject) -> Unit,
) {
    private val draft = RuleEditorPolicy.fromJson(JSONObject(initialRules.toString()))
    private var nameValue = initialName
    private lateinit var body: LinearLayout
    private lateinit var message: TextView
    private var dialog: AlertDialog? = null

    fun show() {
        val scroll = ScrollView(context).apply { isFillViewport = true }
        body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(16)) }
        scroll.addView(body)
        dialog = AlertDialog.Builder(context)
            .setTitle(titleOverride ?: if (nameValue.isBlank()) "New smart playlist" else "Edit smart playlist")
            .setView(scroll)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog?.setOnShowListener {
            dialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                try {
                    val name = nameValue.trim()
                    if (requireName) require(name.isNotEmpty() && name.length <= 100) { "Name must contain 1 to 100 characters." }
                    onSave(name, RuleEditorPolicy.toJson(draft))
                    dialog?.dismiss()
                } catch (error: Exception) {
                    message.text = error.message ?: "Check the playlist name and rule values."
                }
            }
        }
        render()
        dialog?.show()
    }

    private fun render() {
        body.removeAllViews()
        if (requireName) {
            val name = EditText(context).apply {
                hint = "Smart playlist name"
                setSingleLine()
                setText(nameValue)
                setTextColor(AndroidUi.PRIMARY_TEXT)
                setHintTextColor(AndroidUi.SECONDARY_TEXT)
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { nameValue = s?.toString().orEmpty() }
                    override fun afterTextChanged(s: android.text.Editable?) = Unit
                })
            }
            body.addView(name, matchWrap())
        }
        body.addView(AndroidUi.label(context, if (requireName) "Build a collection from the server's shared music rules. Groups can nest; excluded matches remain account-scoped." else "Filter this account's accessible library with the shared nested rule engine.", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, dp(8), 0, dp(8)) })
        renderGroup(body, draft.root, null, 0)
        body.addView(AndroidUi.label(context, "Result options", 16f, bold = true).apply { setPadding(0, dp(12), 0, dp(6)) })
        val limit = EditText(context).apply {
            hint = "Maximum matching tracks (1–5000)"
            setSingleLine()
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(draft.limit)
            setTextColor(AndroidUi.PRIMARY_TEXT)
            setHintTextColor(AndroidUi.SECONDARY_TEXT)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { draft.limit = s?.toString().orEmpty() }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
        }
        body.addView(limit, matchWrap())
        body.addView(AndroidUi.label(context, "Sort matches (optional)", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, dp(7), 0, dp(3)) })
        val sort = listOf("No sort") + RuleEditorPolicy.fields.values.toList()
        val sortSpinner = spinner(sort, (RuleEditorPolicy.fields.keys.indexOf(draft.sortField) + 1).coerceIn(0, sort.lastIndex)) { index ->
            draft.sortField = RuleEditorPolicy.fields.keys.elementAtOrNull(index - 1).orEmpty()
        }
        body.addView(sortSpinner, matchWrap())
        val direction = spinner(listOf("Ascending", "Descending"), if (draft.sortDirection == "desc") 1 else 0) { index -> draft.sortDirection = if (index == 1) "desc" else "asc" }
        body.addView(direction, matchWrap())
        message = AndroidUi.label(context, "", 13f, AndroidUi.ACCENT).apply { setPadding(0, dp(6), 0, 0) }
        body.addView(message, matchWrap())
    }

    private fun renderGroup(parent: LinearLayout, group: RuleEditorGroup, owner: RuleEditorGroup?, depth: Int) {
        val card = AndroidUi.card(context, if (depth == 0) AndroidUi.NAV_PANEL else AndroidUi.CONTENT)
        card.setPadding(dp(12), dp(10), dp(12), dp(10))
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(AndroidUi.label(context, if (depth == 0) "Top-level group" else "Nested group", 14f, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(spinner(listOf("Match all (AND)", "Match any (OR)"), if (group.logic == "or") 1 else 0) { index -> group.logic = if (index == 1) "or" else "and" }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (owner != null) header.addView(AndroidUi.action(context, "Remove group") { owner.entries.remove(group); render() })
        card.addView(header)
        group.entries.forEach { entry ->
            when (entry) {
                is RuleEditorGroup -> renderGroup(card, entry, group, depth + 1)
                is RuleEditorCondition -> renderCondition(card, entry, group)
            }
        }
        val add = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val count = countEntries(draft.root)
        add.addView(AndroidUi.action(context, "+ Condition") {
            if (countEntries(draft.root) >= 100) message.text = "A rule set may have at most 100 conditions and groups."
            else { group.entries.add(RuleEditorCondition()); render() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(5) })
        add.addView(AndroidUi.action(context, "+ Group") {
            if (depth >= 6) message.text = "Rule groups may be nested at most 6 levels."
            else if (countEntries(draft.root) >= 100) message.text = "A rule set may have at most 100 conditions and groups."
            else { group.entries.add(RuleEditorGroup()); render() }
        }.apply { isEnabled = depth < 6 && count < 100 }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(add)
        parent.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(if (depth == 0) 0 else 8) })
    }

    private fun renderCondition(parent: LinearLayout, condition: RuleEditorCondition, owner: RuleEditorGroup) {
        val card = AndroidUi.card(context, AndroidUi.CONTROL)
        val fields = RuleEditorPolicy.fields.keys.toList()
        val fieldIndex = fields.indexOf(condition.field).coerceAtLeast(0)
        card.addView(AndroidUi.label(context, "Condition", 12f, AndroidUi.SECONDARY_TEXT))
        card.addView(spinner(RuleEditorPolicy.fields.values.toList(), fieldIndex) { index ->
            condition.field = fields[index]
            condition.operator = RuleEditorPolicy.operators(condition.field).first()
            condition.rawValue = ""
            render()
        }, matchWrap())
        val operators = RuleEditorPolicy.operators(condition.field)
        card.addView(spinner(operators.map(RuleEditorPolicy::operatorLabel), operators.indexOf(condition.operator).coerceAtLeast(0)) { index ->
            condition.operator = operators[index]
            condition.rawValue = ""
            render()
        }, matchWrap())
        when {
            condition.field == "favorite" -> card.addView(spinner(listOf("True", "False"), if (condition.rawValue.equals("false", true)) 1 else 0) { index ->
                condition.rawValue = if (index == 1) "false" else "true"
            }, matchWrap())
            condition.field == "playlist_ids" && !RuleEditorPolicy.valueIsList(condition.field, condition.operator) -> {
                val options = listOf("Choose a playlist") + playlists.map { it.name }
                val ids = listOf("") + playlists.map { it.id }
                val selected = ids.indexOf(condition.rawValue).coerceAtLeast(0)
                card.addView(spinner(options, selected) { index -> condition.rawValue = ids[index] }, matchWrap())
            }
            else -> {
                val raw = EditText(context).apply {
                    hint = when {
                        RuleEditorPolicy.valueIsList(condition.field, condition.operator) -> "JSON list, e.g. [\"Jazz\",\"Rock\"]"
                        condition.operator == "older_than_days" -> "Number of days"
                        condition.field in setOf("duration_seconds", "play_count", "skip_count") -> "Number"
                        condition.field in setOf("added_at", "last_played_at") -> "ISO date or empty"
                        else -> "Comparison value"
                    }
                    setText(condition.rawValue)
                    setTextColor(AndroidUi.PRIMARY_TEXT)
                    setHintTextColor(AndroidUi.SECONDARY_TEXT)
                    if (condition.field in setOf("duration_seconds", "play_count", "skip_count") || condition.operator == "older_than_days") inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
                    addTextChangedListener(object : android.text.TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { condition.rawValue = s?.toString().orEmpty() }
                        override fun afterTextChanged(s: android.text.Editable?) = Unit
                    })
                }
                card.addView(raw, matchWrap())
            }
        }
        val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        actions.addView(CheckBox(context).apply {
            text = "Exclude matching tracks"
            setTextColor(AndroidUi.PRIMARY_TEXT)
            isChecked = condition.exclude
            setOnCheckedChangeListener { _, checked -> condition.exclude = checked }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(AndroidUi.action(context, "Remove") { owner.entries.remove(condition); render() })
        card.addView(actions)
        parent.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
    }

    private fun spinner(labels: List<String>, selected: Int, params: LinearLayout.LayoutParams? = null, onSelect: (Int) -> Unit): Spinner {
        val view = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_item, labels).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(selected.coerceIn(0, labels.lastIndex.coerceAtLeast(0)))
            var previous = selected
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (position != previous) onSelect(position)
                    previous = position
                }
            }
        }
        if (params != null) view.layoutParams = params
        return view
    }

    private fun countEntries(group: RuleEditorGroup): Int = group.entries.sumOf { entry -> 1 + if (entry is RuleEditorGroup) countEntries(entry) else 0 }
    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()
}
