package com.kevin.personalmusic

/** Unsaved per-section Home rule edits. Null means explicitly restore the server preset. */
internal class HomeRuleDraft {
    private val changes = linkedMapOf<String, String?>()

    fun edit(sectionId: String, rulesJson: String) {
        require(sectionId in HomeSectionSelection.ruleIds) { "This Home section has no editable rules." }
        changes[sectionId] = rulesJson
    }

    fun restorePreset(sectionId: String) {
        require(sectionId in HomeSectionSelection.ruleIds) { "This Home section has no editable rules." }
        changes[sectionId] = null
    }

    fun hasChange(sectionId: String): Boolean = changes.containsKey(sectionId)

    fun isRestore(sectionId: String): Boolean = hasChange(sectionId) && changes[sectionId] == null

    fun rulesForEditing(sectionId: String, effectiveRules: Map<String, String>, defaultRules: Map<String, String>): String? =
        if (changes.containsKey(sectionId)) changes[sectionId] ?: defaultRules[sectionId]
        else effectiveRules[sectionId] ?: defaultRules[sectionId]

    fun snapshot(): Map<String, String?> = changes.toMap()

    fun isEmpty(): Boolean = changes.isEmpty()

    fun clear() = changes.clear()
}
