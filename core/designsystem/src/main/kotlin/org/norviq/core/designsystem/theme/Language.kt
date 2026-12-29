package org.norviq.core.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import org.norviq.core.common.AppLanguage
import org.norviq.core.designsystem.R

/**
 * The language to format numbers and dates in: that of the strings on the screen, whichever Android picked for the
 * device. A phone in Brazilian Portuguese shows the pt-PT strings, and gets their numbers.
 */
@Composable
@ReadOnlyComposable
fun currentAppLanguage(): AppLanguage = AppLanguage.fromTag(stringResource(R.string.ds_language))
