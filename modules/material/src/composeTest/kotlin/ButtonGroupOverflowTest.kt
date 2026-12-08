package top.ltfan.m3x.material

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertFalse

class ButtonGroupOverflowTest {
    @Test
    fun toggleKeepsItsCheckedStateInOverflow() = runComposeUiTest {
        var checked by mutableStateOf(true)
        setContent {
            MaterialTheme {
                ButtonGroup(
                    overflowIndicator = { state ->
                        Button(onClick = state::show) { Text("More") }
                    },
                    modifier = Modifier.width(100.dp),
                ) {
                    clickableItem(onClick = {}, label = "Another action")
                    toggleableItem(
                        checked = checked,
                        label = "Show supporting information",
                        onCheckedChange = { checked = it },
                    )
                }
            }
        }

        val more = onNodeWithText("More")
        val toggle =
            onNode(
                hasText("Show supporting information") and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected),
            )
        more.performSemanticsAction(SemanticsActions.OnClick)
        toggle
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertIsSelected()
            .performSemanticsAction(SemanticsActions.OnClick)
        toggle.assertDoesNotExist()
        runOnIdle { assertFalse(checked) }
        more.performSemanticsAction(SemanticsActions.OnClick)
        toggle.assertIsNotSelected()
    }
}
