package com.damdrop.app.ui.components
import com.damdrop.app.ui.theme.damDropSemantic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.damdrop.app.R

/**
 * Deal-score verdict band, for the chip on the product card. The band
 * decides the chip colours: BEST / GOOD use the drop-green fill,
 * WAIT uses the amber fill, DONT_BUY uses the rise-red fill. Text is
 * dark purple on green/amber (white fails contrast there) and white
 * on red. The score itself lives in Room (DealScoreCalculator); this
 * enum is presentation only — the caller maps its stored band to it.
 */
enum class DealScoreBand {
    BEST,
    GOOD,
    WAIT,
    DONT_BUY,
}

/**
 * Small filled pill badge. Text is dark purple on green / amber / gold
 * fills (white fails contrast on them) and white on red fills.
 */
@Composable
fun DamDropBadge(
    text: String,
    fill: Color,
    modifier: Modifier = Modifier,
    darkText: Boolean = true,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = fill,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = if (darkText) MaterialTheme.damDropSemantic.onAccent else Color.White,
        )
    }
}

/**
 * Product card (theme v2 §7, integration prompt §4). Home-list row:
 * thumbnail, name + shop, current price largest (purple, bold), old
 * price struck through in teal, drop badge, lowest-ever gold badge,
 * last/next check times, pause switch, per-card Check Now.
 *
 * The card takes caller-formatted strings, NOT the Room model: number
 * formatting (Bengali digits, currency symbol) belongs to the caller
 * (e.g. MoneyFormatter) and product names stay English in both modes.
 * The caller computes the badge rule (gold badge only when the current
 * price is at or below the recorded lowest price) and passes
 * [isLowestEver]. No thumbnail loading here — no image library is
 * allowed; the wallet-mark placeholder stands in until a thumbnail
 * slot is wired by the screens.
 *
 * A paused card is greyed out, shows "Checks paused", and its Check Now
 * button is disabled (a paused product is skipped by checks).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductCard(
    name: String,
    shop: String,
    currentPriceText: String,
    modifier: Modifier = Modifier,
    oldPriceText: String? = null,
    dropBadgeText: String? = null,
    subtitleText: String? = null,
    isLowestEver: Boolean = false,
    fakeDiscountBadgeText: String? = null,
    dealScoreBadgeText: String? = null,
    dealScoreBand: DealScoreBand? = null,
    hasNote: Boolean = false,
    reminderText: String? = null,
    lastCheckedText: String? = null,
    nextCheckText: String? = null,
    paused: Boolean = false,
    /** Feature 13: caller-formatted "Snoozed until <date>" line, null when not snoozed. */
    snoozeLine: String? = null,
    onCheckNow: (() -> Unit)? = null,
    onPauseToggle: ((Boolean) -> Unit)? = null,
    onUnmute: (() -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    onOverflowClick: (() -> Unit)? = null,
    onClick: () -> Unit = {},
) {
    val semantic = MaterialTheme.damDropSemantic
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (paused) {
                MaterialTheme.colorScheme.surfaceVariant
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.alpha(if (paused) 0.6f else 1f),
                verticalAlignment = Alignment.Top,
            ) {
                // Shop monogram tile (visual system §6): no image library.
                ShopMonogram(shop = shop)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = shop,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = currentPriceText,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (oldPriceText != null) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = oldPriceText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                                textDecoration = TextDecoration.LineThrough,
                            )
                        }
                    }
                    if (subtitleText != null) {
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    if (hasNote || reminderText != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            if (hasNote) {
                                Icon(
                                    imageVector = Icons.Outlined.EditNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            if (reminderText != null) {
                                if (hasNote) Spacer(Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Outlined.Notifications,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = reminderText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (onShareClick != null) {
                    IconButton(onClick = onShareClick) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = stringResource(R.string.v4_share),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (onOverflowClick != null) {
                    IconButton(onClick = onOverflowClick) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // Badges: drop, lowest-ever gold, fake-discount warning, deal score.
            if (dropBadgeText != null || isLowestEver || fakeDiscountBadgeText != null ||
                dealScoreBadgeText != null
            ) {
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (dropBadgeText != null) {
                        DamDropBadge(
                            text = dropBadgeText,
                            fill = semantic.drop,
                            darkText = true,
                        )
                    }
                    if (isLowestEver) {
                        DamDropBadge(
                            text = stringResource(R.string.summary_lowest),
                            fill = semantic.goldBadge,
                            darkText = true,
                        )
                    }
                    if (fakeDiscountBadgeText != null) {
                        DamDropBadge(
                            text = fakeDiscountBadgeText,
                            fill = semantic.target,
                            darkText = true,
                        )
                    }
                    if (dealScoreBadgeText != null && dealScoreBand != null) {
                        val (fill, darkText) = when (dealScoreBand) {
                            DealScoreBand.BEST, DealScoreBand.GOOD ->
                                semantic.drop to true
                            DealScoreBand.WAIT -> semantic.target to true
                            // Audit #3 L2: white text on dark `rise`
                            // (#E57373) is 2.99:1. `riseFill` is #C62828
                            // in both themes — white on it is 5.62:1.
                            DealScoreBand.DONT_BUY -> semantic.riseFill to false
                        }
                        DamDropBadge(
                            text = dealScoreBadgeText,
                            fill = fill,
                            darkText = darkText,
                        )
                    }
                }
            }

            if (lastCheckedText != null || nextCheckText != null) {
                Spacer(Modifier.height(8.dp))
                if (lastCheckedText != null) {
                    Text(
                        text = lastCheckedText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (nextCheckText != null) {
                    Text(
                        text = nextCheckText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (paused) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.v4_check_paused),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    // Audit #3 N1: theme-aware coral text (darkened coral
                    // in light, light coral in dark) instead of the raw
                    // CoralDark import — the pack rule is no hardcoded
                    // colours in composables.
                    color = semantic.coralText,
                )
            }

            // Feature 13: mute indicator + one-tap unmute. Snooze only
            // affects notifications - checks/history keep running.
            if (snoozeLine != null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = snoozeLine,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = semantic.coralText,
                    )
                    if (onUnmute != null) {
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = onUnmute) {
                            Text(stringResource(R.string.v4_unmute))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onCheckNow != null) {
                    OutlinedButton(
                        onClick = onCheckNow,
                        enabled = !paused,
                    ) {
                        Text(text = stringResource(R.string.check_now))
                    }
                }
                Spacer(Modifier.weight(1f))
                if (onPauseToggle != null) {
                    Switch(
                        checked = !paused,
                        onCheckedChange = { checked -> onPauseToggle(!checked) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = MaterialTheme.colorScheme.tertiary,
                            uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            uncheckedTrackColor = MaterialTheme.colorScheme.outline,
                        ),
                    )
                }
            }
        }
    }
}
