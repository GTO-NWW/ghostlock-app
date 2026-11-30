package com.ghostlock.manager

import com.ghostlock.manager.profile.Capabilities
import com.ghostlock.manager.profile.Groups
import me.weishu.kernelsu.Natives
import org.json.JSONArray
import org.json.JSONObject

/**
 * A local root-profile template, stored verbatim by `ksud profile set-template`
 * in `/data/adb/ksu/profile/templates/<id>`.
 *
 * The JSON shape follows KernelSU v3.3.1 `data/model/TemplateInfo.kt` so files
 * written by the official manager stay readable here and vice versa:
 * `groups`/`capabilities`/`flags` are **enum constant names**, `namespace` is a
 * [Natives.Namespace] name, and unknown names are ignored instead of failing the
 * whole document (a template written for a newer kernel must not break the UI).
 *
 * Templates are a convenience only: the kernel stores `template_name` but never
 * resolves it, so [toProfile] is what actually gives the profile its values.
 */
data class ProfileTemplate(
    val id: String,
    val name: String = "",
    val description: String = "",
    val author: String = "",
    val uid: Int = Natives.ROOT_UID,
    val gid: Int = Natives.ROOT_GID,
    val groups: List<Int> = emptyList(),
    val capabilities: List<Int> = emptyList(),
    val context: String = AppProfileRules.DEFAULT_DOMAIN,
    val namespace: Int = Natives.Namespace.INHERITED.ordinal,
    val rules: List<String> = emptyList(),
    val flags: List<Int> = listOf(FLAG_NO_NEW_PRIVS),
) {
    /**
     * Expands the template into [profile], keeping the grant and the package
     * identity. `rootUseDefault = false` + `rootTemplate = id` is exactly what the
     * official manager writes, so the kernel can report which template is in use.
     */
    fun toProfile(profile: Natives.Profile): Natives.Profile = profile.copy(
        allowSu = true,
        rootUseDefault = false,
        rootTemplate = id,
        uid = uid,
        gid = gid,
        groups = groups,
        capabilities = capabilities,
        context = context,
        namespace = namespace,
        flags = if (flags.contains(FLAG_NO_NEW_PRIVS)) AppProfileRules.FLAG_NO_NEW_PRIVS else 0L,
    )

    val rulesText: String get() = rules.joinToString("\n")

    fun toJson(): String = JSONObject().apply {
        put("id", id)
        put("name", name.ifBlank { id })
        put("description", description.ifBlank { id })
        if (author.isNotEmpty()) put("author", author)
        put("namespace", Natives.Namespace.entries[namespace.coerceIn(0, 2)].name)
        put("uid", uid)
        put("gid", gid)
        if (groups.isNotEmpty()) {
            put("groups", JSONArray(Groups.all.filter { groups.contains(it.gid) }.map { it.key }))
        }
        if (capabilities.isNotEmpty()) {
            put(
                "capabilities",
                JSONArray(
                    Capabilities.all.filter { capabilities.contains(it.bit) }.map { it.key },
                ),
            )
        }
        if (context.isNotEmpty()) put("context", context)
        if (rules.isNotEmpty()) put("rules", JSONArray(rules))
        put("flags", JSONArray(listOf(NO_NEW_PRIVS_NAME)))
    }.toString(2)

    companion object {
        const val FLAG_NO_NEW_PRIVS = 0
        private const val NO_NEW_PRIVS_NAME = "NO_NEW_PRIVS"

        /** `null` when the text is not a JSON object or has no `id`. */
        fun fromJson(text: String, language: String = "en"): ProfileTemplate? = runCatching {
            val json = JSONObject(text)
            val id = json.optString("id").takeIf { it.isNotBlank() } ?: return null
            ProfileTemplate(
                id = id,
                name = localized(json, "name", language).ifBlank { id },
                description = localized(json, "description", language),
                author = json.optString("author"),
                uid = json.optInt("uid", Natives.ROOT_UID),
                gid = json.optInt("gid", Natives.ROOT_GID),
                groups = names(json.optJSONArray("groups")).mapNotNull { Groups.find(it)?.gid },
                capabilities = names(json.optJSONArray("capabilities"))
                    .mapNotNull { Capabilities.find(it)?.bit },
                context = json.optString("context").takeIf { it.isNotBlank() }
                    ?: AppProfileRules.DEFAULT_DOMAIN,
                namespace = namespaceOrdinal(json.optString("namespace")),
                rules = strings(json.optJSONArray("rules")),
                flags = names(json.optJSONArray("flags"))
                    .mapNotNull { name -> runCatching { Natives.ProfileFlag.valueOf(name).ordinal }.getOrNull() }
                    .ifEmpty { listOf(FLAG_NO_NEW_PRIVS) },
            )
        }.getOrNull()

        private fun localized(json: JSONObject, key: String, language: String): String {
            val fallback = json.optString(key)
            val locales = json.optJSONObject("locales") ?: return fallback
            return locales.optJSONObject(language)?.optString(key)
                ?: locales.optJSONObject(language.substringBefore('_'))?.optString(key)
                ?: fallback
        }

        private fun names(array: JSONArray?): List<String> {
            if (array == null) return emptyList()
            return (0 until array.length()).mapNotNull { index ->
                /* `name.uppercase()` matches upstream, which is case-insensitive. */
                array.optString(index).takeIf { it.isNotBlank() }?.uppercase()
            }
        }

        private fun strings(array: JSONArray?): List<String> {
            if (array == null) return emptyList()
            return (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
        }

        private fun namespaceOrdinal(name: String): Int {
            val wanted = name.uppercase()
            return Natives.Namespace.entries.firstOrNull { it.name == wanted }?.ordinal
                ?: Natives.Namespace.INHERITED.ordinal
        }
    }
}
