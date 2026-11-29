package top.ltfan.m3x.settingspage

import top.ltfan.m3x.resource.Resource

/**
 * A built-in validation issue exposed as a resource.
 *
 * ### Resolution
 * - Use this resource in a custom validator to reuse the renderer's built-in issue translations.
 * - The Material adapter localizes [issue] when this resource is carried by
 *   [SettingsCommitResult.CustomIssue].
 * - [value] returns the fixed fallback text for consumers that read the resource directly.
 *
 * @property issue the structured validation reason
 */
public data class SettingsIssueResource(
    public val issue: SettingsValidation.Issue,
) : Resource.Global<String> {
    override val value: String
        get() = SettingsValidation.run { issue.message() }
}

/** Presentation metadata. UI adapters decide how to render the optional icon resource. */
public interface SettingsResources {
    public val label: Resource<String>
    public val description: Resource<String?>?
        get() = null

    public val icon: Resource<*>?
        get() = null
}
