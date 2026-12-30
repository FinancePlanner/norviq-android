package org.norviq.core.ui.onboarding

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.component.ToastBanner
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.ui.ToastMessage
import org.norviq.core.ui.asString

private const val DISABLED_ALPHA = 0.5f

/**
 * A step of setting up: the bar with back and title, [topAccessory] and [content] that scroll, and a foot. The foot is
 * a button at the right if there is a [primaryActionTitle] with an [onPrimaryAction], and else [footer]. A [footer]
 * keeps itself clear of the navigation bar of the phone and of the keyboard; the scaffold does that for its button
 * only.
 *
 * A [banner] lies over the top of the content and covers its head, so the caller takes it away again.
 */
@Composable
fun OnboardingStepScaffold(
    title: String,
    @DrawableRes icon: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    primaryActionTitle: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    primaryEnabled: Boolean = true,
    primaryLoading: Boolean = false,
    showsArrow: Boolean = false,
    primaryTestTag: String = "onboardingPrimaryActionButton",
    banner: ToastMessage? = null,
    contentHorizontalPadding: Dp = 20.dp,
    contentMaxWidth: Dp? = null,
    topAccessory: @Composable ColumnScope.() -> Unit = {},
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val hasDefaultFoot = primaryActionTitle != null && onPrimaryAction != null
    Column(modifier.fillMaxSize().background(NorviqTheme.colors.page)) {
        OnboardingNavBar(title, icon, onBack)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // Without a foot, the content has to keep clear of the navigation bar of the phone itself.
            val sides = if (hasDefaultFoot || footer != null) {
                WindowInsetsSides.Horizontal
            } else {
                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(sides)),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    Modifier
                        .widthIn(max = contentMaxWidth ?: Dp.Unspecified)
                        .fillMaxWidth()
                        .padding(horizontal = contentHorizontalPadding)
                        .padding(bottom = NorviqTheme.spacing.lg)
                ) {
                    topAccessory()
                    content()
                }
            }
            if (banner != null) {
                ToastBanner(
                    banner.text.asString(),
                    banner.style,
                    Modifier.padding(horizontal = NorviqTheme.spacing.lg, vertical = NorviqTheme.spacing.sm)
                )
            }
        }
        if (primaryActionTitle != null && onPrimaryAction != null) {
            FootStrip {
                CapsuleButton(
                    primaryActionTitle,
                    onPrimaryAction,
                    modifier = Modifier.testTag(primaryTestTag),
                    enabled = primaryEnabled,
                    loading = primaryLoading,
                    showsArrow = showsArrow,
                    disabledAlpha = DISABLED_ALPHA,
                    padding = PaddingValues(horizontal = NorviqTheme.spacing.xl, vertical = NorviqTheme.spacing.md)
                )
            }
        } else {
            footer?.invoke()
        }
    }
}
