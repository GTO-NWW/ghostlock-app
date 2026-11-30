package com.ghostlock.manager

import org.json.JSONArray

/** One row of `ksud module list` (a `module.prop` map plus the flags ksud adds). */
data class ModuleEntry(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val enabled: Boolean,
    val update: Boolean,
    val remove: Boolean,
    val hasAction: Boolean,
) {
    companion object {
        /**
         * Parses the JSON array emitted by `ksud module list`
         * (userspace/ksud/src/module.rs `list_module`): every entry is an object of
         * module.prop string fields plus `enabled`/`update`/`remove`/`action`.
         */
        fun parse(json: String): List<ModuleEntry> {
            val array = JSONArray(json.trim())
            val entries = ArrayList<ModuleEntry>(array.length())
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                if (id.isEmpty()) continue
                entries += ModuleEntry(
                    id = id,
                    name = item.optString("name", id),
                    version = item.optString("version"),
                    author = item.optString("author"),
                    description = item.optString("description"),
                    enabled = item.optString("enabled").toBoolean(),
                    update = item.optString("update").toBoolean(),
                    remove = item.optString("remove").toBoolean(),
                    hasAction = item.optString("action").toBoolean(),
                )
            }
            return entries.sortedBy { it.name.lowercase() }
        }
    }
}
