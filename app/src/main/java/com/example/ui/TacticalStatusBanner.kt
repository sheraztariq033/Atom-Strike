package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SupplyEmerald

/**
 * Shared dynamic status banner with built-in WCAG 2.2 SC 4.1.3 live region semantics.
 *
 * Maps [isError] to [LiveRegionMode.Assertive] (ARIA19) for error states and
 * [LiveRegionMode.Polite] (ARIA22) for non-error status feedback. Optional interactive
 * controls placed in [trailingAction] remain separate clickable semantics nodes.
 */
@Composable
fun TacticalStatusBanner(
    message: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
    title: String? = null,
    containerColor: Color = (if (isError) SignalCrimson else SupplyEmerald).copy(alpha = 0.14f),
    border: BorderStroke? = BorderStroke(1.dp, (if (isError) SignalCrimson else SupplyEmerald).copy(alpha = 0.65f)),
    shape: Shape = RoundedCornerShape(8.dp),
    tonalElevation: Dp = 0.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    titleStyle: TextStyle = MaterialTheme.typography.titleSmall,
    titleColor: Color = HudTextPrimary,
    messageStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    messageColor: Color = HudTextPrimary,
    messageMaxLines: Int = Int.MAX_VALUE,
    messageOverflow: TextOverflow = TextOverflow.Clip,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val liveRegionMode = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite

    Surface(
        modifier = modifier.statusLiveRegion(liveRegionMode),
        shape = shape,
        color = containerColor,
        border = border,
        tonalElevation = tonalElevation,
    ) {
        if (leadingContent != null || trailingAction != null) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(contentPadding),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leadingContent?.invoke()
                StatusBannerTextContent(
                    title = title,
                    message = message,
                    titleStyle = titleStyle,
                    titleColor = titleColor,
                    messageStyle = messageStyle,
                    messageColor = messageColor,
                    messageMaxLines = messageMaxLines,
                    messageOverflow = messageOverflow,
                    modifier = Modifier.weight(1f),
                )
                trailingAction?.invoke()
            }
        } else {
            StatusBannerTextContent(
                title = title,
                message = message,
                titleStyle = titleStyle,
                titleColor = titleColor,
                messageStyle = messageStyle,
                messageColor = messageColor,
                messageMaxLines = messageMaxLines,
                messageOverflow = messageOverflow,
                modifier = Modifier.padding(contentPadding),
            )
        }
    }
}

@Composable
private fun StatusBannerTextContent(
    title: String?,
    message: String,
    titleStyle: TextStyle,
    titleColor: Color,
    messageStyle: TextStyle,
    messageColor: Color,
    messageMaxLines: Int,
    messageOverflow: TextOverflow,
    modifier: Modifier = Modifier,
) {
    if (title != null) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = titleStyle,
                fontWeight = FontWeight.SemiBold,
                color = titleColor,
            )
            Text(
                text = message,
                style = messageStyle,
                color = messageColor,
                maxLines = messageMaxLines,
                overflow = messageOverflow,
            )
        }
    } else {
        Text(
            text = message,
            style = messageStyle,
            color = messageColor,
            maxLines = messageMaxLines,
            overflow = messageOverflow,
            modifier = modifier,
        )
    }
}
