// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.initPreview

@Composable
@Suppress("UNUSED_PARAMETER")
fun MainSettingsScreen(
    onClickAbout: () -> Unit,
    onClickTextCorrection: () -> Unit,
    onClickPreferences: () -> Unit,
    onClickToolbar: () -> Unit,
    onClickGestureTyping: () -> Unit,
    onClickDataGathering: () -> Unit,
    onClickAdvanced: () -> Unit,
    onClickAppearance: () -> Unit,
    onClickLanguage: () -> Unit,
    onClickLayouts: () -> Unit,
    onClickDictionaries: () -> Unit,
    onClickAi: () -> Unit,
    onClickBack: () -> Unit,
) {
    val obsidianScheme = MaterialTheme.colorScheme.copy(
        background = Color(0xFF0D0F18),
        surface = Color(0xFF0D0F18),
        surfaceContainer = Color(0xFF11131F),
        surfaceVariant = Color(0xFF171923),
        onBackground = Color(0xFFF3F5FC),
        onSurface = Color(0xFFF3F5FC),
        onSurfaceVariant = Color(0xFF9EA5C4),
        primary = Color(0xFF787FE8),
        outline = Color(0xFF2B2F44),
        outlineVariant = Color(0xFF2B2F44)
    )
    MaterialTheme(colorScheme = obsidianScheme) {
        SearchSettingsScreen(
            onClickBack = onClickBack,
            title = stringResource(R.string.ime_settings),
            settings = emptyList(),
        ) {
            val enabledSubtypes = SubtypeSettings.getEnabledSubtypes(true)
            val langSummary = enabledSubtypes.joinToString(", ") { it.displayName() }
            Scaffold(
                containerColor = Color(0xFF0D0F18),
                contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0D0F18))
                        .verticalScroll(rememberScrollState())
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Glowing Indigo MHRBoard Hub Hero Banner Card (Mockup 5)
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, Color(0xFF787FE8).copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFF474FB8),
                                        Color(0xFF282D5C),
                                        Color(0xFF191D38)
                                    )
                                )
                            )
                            .clickable(onClick = onClickAi)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ai_assist),
                                contentDescription = null,
                                tint = Color(0xFFB8BEFF),
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = stringResource(R.string.ai_hub_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = stringResource(R.string.ai_hub_hero_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFD6DAEE)
                            )
                            Spacer(Modifier.height(2.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFF39DCEB),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(onClick = onClickAi)
                            ) {
                                Text(
                                    text = "${stringResource(R.string.ai_hub_open_btn)} →",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF091A26),
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    // Group 1: Typing & Languages
                    SettingsCategoryTitle(stringResource(R.string.settings_group_typing))
                    SettingsGroupCard {
                        SettingsGroupRow(
                            title = stringResource(R.string.language_and_layouts_title),
                            subtitle = langSummary.ifEmpty { stringResource(R.string.settings_sub_layouts) },
                            iconRes = R.drawable.ic_settings_languages,
                            onClick = onClickLanguage
                        )
                        SettingsHairline()
                        SettingsGroupRow(
                            title = stringResource(R.string.settings_screen_preferences),
                            subtitle = stringResource(R.string.settings_sub_preferences),
                            iconRes = R.drawable.ic_settings_preferences,
                            onClick = onClickPreferences
                        )
                        SettingsHairline()
                        SettingsGroupRow(
                            title = stringResource(R.string.settings_screen_appearance),
                            subtitle = stringResource(R.string.settings_sub_appearance),
                            iconRes = R.drawable.ic_settings_appearance,
                            onClick = onClickAppearance
                        )
                        SettingsHairline()
                        SettingsGroupRow(
                            title = stringResource(R.string.settings_screen_toolbar),
                            subtitle = stringResource(R.string.settings_sub_toolbar),
                            iconRes = R.drawable.ic_settings_toolbar,
                            onClick = onClickToolbar
                        )
                    }

                    // Group 2: Correction & Tools
                    SettingsCategoryTitle(stringResource(R.string.settings_group_tools))
                    SettingsGroupCard {
                        if (JniUtils.sHaveGestureLib) {
                            SettingsGroupRow(
                                title = stringResource(R.string.settings_screen_gesture),
                                subtitle = stringResource(R.string.settings_sub_gesture),
                                iconRes = R.drawable.ic_settings_gesture,
                                onClick = onClickGestureTyping
                            )
                            SettingsHairline()
                        }
                        SettingsGroupRow(
                            title = stringResource(R.string.settings_screen_correction),
                            subtitle = stringResource(R.string.settings_sub_correction),
                            iconRes = R.drawable.ic_settings_correction,
                            onClick = onClickTextCorrection
                        )
                        SettingsHairline()
                        SettingsGroupRow(
                            title = stringResource(R.string.settings_screen_secondary_layouts),
                            subtitle = stringResource(R.string.settings_sub_layouts),
                            iconRes = R.drawable.ic_settings_layout,
                            onClick = onClickLayouts
                        )
                        SettingsHairline()
                        SettingsGroupRow(
                            title = stringResource(R.string.dictionary_settings_category),
                            subtitle = stringResource(R.string.settings_sub_dictionaries),
                            iconRes = R.drawable.ic_dictionary,
                            onClick = onClickDictionaries
                        )
                    }

                    // Group 3: System & About
                    SettingsCategoryTitle(stringResource(R.string.settings_group_system))
                    SettingsGroupCard {
                        SettingsGroupRow(
                            title = stringResource(R.string.settings_screen_advanced),
                            subtitle = stringResource(R.string.settings_sub_advanced),
                            iconRes = R.drawable.ic_settings_advanced,
                            onClick = onClickAdvanced
                        )
                        SettingsHairline()
                        SettingsGroupRow(
                            title = stringResource(R.string.settings_screen_about),
                            subtitle = stringResource(R.string.settings_sub_about),
                            iconRes = R.drawable.ic_settings_about,
                            onClick = onClickAbout
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = Color(0xFF8C9EFF),
        modifier = Modifier.padding(start = 6.dp, top = 4.dp)
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF171923),
        border = BorderStroke(1.dp, Color(0xFF2B2F44)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun SettingsHairline() {
    HorizontalDivider(
        color = Color(0xFF2B2F44),
        modifier = Modifier.padding(horizontal = 14.dp)
    )
}

@Composable
private fun SettingsGroupRow(
    title: String,
    subtitle: String,
    iconRes: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = Color(0xFF232638),
            border = BorderStroke(1.dp, Color(0xFF2E334B)),
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = Color(0xFFA7ADFF),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFF3F5FC),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF8C93B2),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        CompositionLocalProvider(LocalContentColor provides Color(0xFF8C93B2)) {
            NextScreenIcon()
        }
    }
}

@Preview
@Composable
private fun PreviewScreen() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            MainSettingsScreen({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        }
    }
}
