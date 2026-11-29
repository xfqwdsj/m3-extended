package top.ltfan.m3x.settingspage.material

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import top.ltfan.m3x.resource.compose.resolve
import top.ltfan.m3x.settingspage.SettingsIssueResource
import top.ltfan.m3x.settingspage.compose.SettingsPresentationError

/**
 * Optional localized text for a caller's own UI. Persistence exception messages are deliberately
 * excluded; the original cause remains available for diagnostics. Store the callback value in
 * observable state and call this function in composition.
 */
@Composable
public fun SettingsPresentationError.localizedMessage(
    labels: SettingsPageLabels = remember { SettingsPageLabels() },
): String =
    when (this) {
        is ReadFailed -> labels.readFailed.resolve()
        is WriteFailed -> labels.writeFailed.resolve()
        is InvalidConfiguration -> issue.localizedMessage()
        is MissingCustomEditor -> labels.customEditorMissing(item.rendererKey.id).resolve()
        is EditFailed ->
            when (val error = reason) {
                InvalidInput -> labels.invalidNumber.resolve()
                is Commit ->
                    when (val result = error.result) {
                        AcceptedLocally -> ""
                        Unavailable -> labels.unavailable.resolve()
                        InvalidCandidateType -> labels.invalidNumber.resolve()
                        is BuiltInIssue -> result.issue.localizedMessage()
                        is CustomIssue ->
                            when (val message = result.message) {
                                is SettingsIssueResource -> message.issue.localizedMessage()
                                else -> message.resolve()
                            }
                    }
            }
    }
