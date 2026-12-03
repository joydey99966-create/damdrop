package com.damdrop.app.ui.components
import com.damdrop.app.ui.theme.damDropSemantic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight

/**
 * Section header (theme v2 §7): bold purple title + an optional coral
 * "See all" text button on the right.
 *
 * The action text uses theme-aware coral
 * ([MaterialTheme.damDropSemantic.coralText]) in bold 14sp: plain coral
 * on the cream background fails the 4.5:1 body-text rule, and 14sp bold
 * counts as large text (3:1), which the coral text colour passes in
 * both themes (3.56:1 light / 7.21:1 dark).
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.damDropSemantic.coralText,
                )
            }
        }
    }
}
