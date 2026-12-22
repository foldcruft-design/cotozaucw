package com.koto.companion.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.koto.companion.domain.model.DeviceCapabilityId
import com.koto.companion.domain.model.MascotSkinRules
import com.koto.companion.domain.model.MascotState
import com.koto.companion.domain.model.OnboardingLogic
import com.koto.companion.domain.tools.DeviceCapabilityChecker
import com.koto.companion.ui.components.KotoGlassCard
import com.koto.companion.ui.components.KotoPrimaryButton
import com.koto.companion.ui.components.KotoSecondaryButton
import com.koto.companion.ui.mascot.KotoMascotView
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.viewmodel.KotoViewModel
import java.util.Calendar

/**
 * First-launch and major-update Liquid Glass setup wizard for Koto.
 * Lets the user grant each real Android permission individually or skip optional permissions
 * without blocking the rest of the application.
 */
@Composable
fun OnboardingScreen(
    vm: KotoViewModel,
    onRequestCapability: (DeviceCapabilityId) -> Unit,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val g = LocalKotoGlass.current
    val safTree by vm.safTreeUri.collectAsState()
    val skinSettings by vm.mascotSkinSettings.collectAsState()
    val effectiveSkinId = remember(skinSettings) {
        MascotSkinRules.resolveEffectiveSkinId(skinSettings, Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
    }
    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val entries = remember(context, safTree, refreshTick) {
        DeviceCapabilityChecker.inspectAll(context, safTree)
    }
    val grantedCount = remember(entries) { OnboardingLogic.countGranted(entries) }
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = KotoSpacing.md,
                end = KotoSpacing.md,
                top = KotoSpacing.md,
                bottom = KotoSpacing.md
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    KotoMascotView(
                        state = MascotState.JOY,
                        skinId = effectiveSkinId,
                        customSkins = skinSettings.customSkins,
                        animationsEnabled = !skinSettings.animationsDisabled,
                        size = 112.dp
                    )
                    Text(
                        text = "Добро пожаловать в Koto",
                        style = MaterialTheme.typography.headlineSmall,
                        color = g.textPrimary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Подключите нужные возможности по отдельности. Необязательные разрешения можно пропустить — остальные функции продолжат работать.",
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Подключено: $grantedCount из ${entries.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = g.oliveAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            items(entries, key = { it.id.name }) { entry ->
                CapabilityCard(
                    entry = entry,
                    onAction = { onRequestCapability(entry.id) }
                )
            }
        }

        KotoGlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = KotoSpacing.md, end = KotoSpacing.md, top = 6.dp, bottom = navBarBottom + 12.dp),
            padding = PaddingValues(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                KotoSecondaryButton(
                    text = "Пропустить",
                    modifier = Modifier.weight(1f),
                    onClick = onFinish
                )
                KotoPrimaryButton(
                    text = "Готово",
                    icon = Icons.Outlined.Check,
                    modifier = Modifier.weight(1f),
                    onClick = onFinish
                )
            }
        }
    }
}
