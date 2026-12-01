package com.omnipad.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnipad.ACTION_SET_PROFILE
import com.omnipad.ACTION_SET_TYPE
import com.omnipad.ACTION_START
import com.omnipad.ACTION_STOP
import com.omnipad.DEFAULT_PROFILE
import com.omnipad.EXTRA_AUTOMATION_PROFILE
import com.omnipad.EXTRA_AUTOMATION_TYPE
import com.omnipad.R
import com.omnipad.RemapStore
import com.omnipad.automationShellCommand
import com.omnipad.ui.Hint
import com.omnipad.ui.SurfaceCard

/** Settings > About > Automation: the public actions, each with a shell command to copy. */
@Composable
fun AutomationPage() {
    val context = LocalContext.current
    val pkg = context.packageName
    // A real profile name in the example when there is one, else "default".
    val profileExample = RemapStore.profiles(context).map { it.name }.firstOrNull { it != DEFAULT_PROFILE } ?: "default"
    SurfaceCard { Hint(stringResource(R.string.automation_intro, pkg)) }
    CommandCard(
        stringResource(R.string.automation_start), automationShellCommand(pkg, ACTION_START, activity = true),
        stringResource(R.string.automation_start_hint),
    )
    CommandCard(stringResource(R.string.automation_stop), automationShellCommand(pkg, ACTION_STOP))
    CommandCard(stringResource(R.string.automation_set_type), automationShellCommand(pkg, ACTION_SET_TYPE, EXTRA_AUTOMATION_TYPE to "ps5"))
    CommandCard(
        stringResource(R.string.automation_set_profile),
        automationShellCommand(pkg, ACTION_SET_PROFILE, EXTRA_AUTOMATION_PROFILE to profileExample),
        stringResource(R.string.automation_saved_hint),
    )
}

@Composable
private fun CommandCard(title: String, command: String, hint: String? = null) {
    val context = LocalContext.current
    SurfaceCard(spacing = 8.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(
                onClick = {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(title, command))
                    Toast.makeText(context, R.string.automation_copied, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.automation_copy)) }
        }
        // Commands stay left to right in every language.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr,
        ) {
            SelectionContainer { Text(command, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
        }
        if (hint != null) Hint(hint)
    }
}
