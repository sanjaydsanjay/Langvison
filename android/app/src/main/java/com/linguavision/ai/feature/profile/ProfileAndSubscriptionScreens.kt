package com.linguavision.ai.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.linguavision.ai.core.designsystem.components.GlassCard
import com.linguavision.ai.core.designsystem.components.GradientPrimaryButton
import com.linguavision.ai.core.designsystem.components.PreviewModeBanner
import com.linguavision.ai.core.designsystem.components.SecondaryOutlineButton
import com.linguavision.ai.core.designsystem.components.StatusPill
import com.linguavision.ai.core.designsystem.components.TopBarWithBack
import com.linguavision.ai.core.designsystem.theme.AccentCyan
import com.linguavision.ai.core.designsystem.theme.AccentCyanBright
import com.linguavision.ai.core.designsystem.theme.AccentPurpleSoft
import com.linguavision.ai.core.designsystem.theme.BrandGradientBrush
import com.linguavision.ai.core.designsystem.theme.NavyGlowBackground
import com.linguavision.ai.core.designsystem.theme.StatusSuccess
import com.linguavision.ai.core.designsystem.theme.StatusWarning
import com.linguavision.ai.core.designsystem.theme.TextPrimary
import com.linguavision.ai.domain.model.ComingSoonFeature
import com.linguavision.ai.domain.model.PlanConfig
import com.linguavision.ai.domain.model.UserProfile
import com.linguavision.ai.domain.repository.PreviewCatalog

// Screen 19: Premium Subscription
@Composable
fun PremiumSubscriptionScreen(
    highlightFeature: String?,
    plans: List<PlanConfig> = listOf(PreviewCatalog.freePlan, PreviewCatalog.premiumPlan),
    onBack: () -> Unit
) {
    val free = plans.firstOrNull { it.tier.code == "free" } ?: PreviewCatalog.freePlan
    val premium = plans.firstOrNull { it.tier.code == "premium" } ?: PreviewCatalog.premiumPlan

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
    ) {
        TopBarWithBack(
            title = "Subscription Plans",
            subtitle = "Limits configurable by backend admin",
            onBack = onBack
        )
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                PreviewModeBanner("No pricing is invented here and no unlimited processing is promised. Billing integration comes after core release.")
            }
            if (!highlightFeature.isNullOrBlank()) {
                item {
                    StatusPill("Requested feature: $highlightFeature", color = AccentPurpleSoft)
                }
            }
            item { PlanComparisonCard(plan = free, isCurrent = true, isHighlighted = false) }
            item { PlanComparisonCard(plan = premium, isCurrent = false, isHighlighted = true) }
            item {
                SecondaryOutlineButton(
                    text = "Back (Billing Not Active in v1 Preview)",
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun PlanComparisonCard(
    plan: PlanConfig,
    isCurrent: Boolean,
    isHighlighted: Boolean
) {
    GlassCard(selected = isHighlighted) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isHighlighted) Icons.Rounded.WorkspacePremium else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = if (isHighlighted) AccentPurpleSoft else AccentCyanBright
                )
                Spacer(Modifier.width(8.dp))
                Text(plan.displayName, style = MaterialTheme.typography.titleLarge)
            }
            if (isCurrent) {
                StatusPill("Current Tier", color = StatusSuccess)
            } else {
                StatusPill("Higher Limits", color = AccentPurpleSoft)
            }
        }
        Spacer(Modifier.height(12.dp))
        PlanBullet("Sample limit: ${plan.monthlyJobLimit} jobs / period")
        PlanBullet("Sample quota: ${plan.monthlyMinutesLimit.toInt()} processing minutes")
        PlanBullet("Max upload: ${plan.maxUploadSizeMb} MB · Priority: ${plan.queuePriority}")
        PlanBullet("Qualities: ${plan.allowedResolutions.joinToString { it.label }}")
        PlanBullet("Audio formats: ${plan.allowedAudioFormats.joinToString { it.label }}")
        PlanBullet("Hardcoded subtitles & styling: ${if (plan.allowHardcodedSubs) "Included" else "Basic only"}")
        PlanBullet("Optional diarization / Demucs: ${if (plan.allowDiarization) "Enabled when configured" else "Not included"}")
    }
}

@Composable
private fun PlanBullet(text: String) {
    Row(
        modifier = Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.CheckCircle, null, tint = AccentCyan, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
    }
}

// Screen 20: User Profile
@Composable
fun UserProfileScreen(
    profile: UserProfile = PreviewCatalog.sampleProfile,
    isLiveSession: Boolean = false,
    onOpenSubscription: () -> Unit,
    onOpenComingSoon: (ComingSoonFeature) -> Unit,
    onLogout: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Profile & Settings", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(BrandGradientBrush),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.Person, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(profile.fullName, style = MaterialTheme.typography.titleLarge)
                        Text(profile.email, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(6.dp))
                        StatusPill(
                            text = if (isLiveSession) "${profile.planTier.displayName} · Live Session" else "${profile.planTier.displayName} · Preview",
                            color = AccentCyanBright
                        )
                    }
                }
            }
        }
        item {
            GlassCard(onClick = onOpenSubscription) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.WorkspacePremium, null, tint = AccentPurpleSoft)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Manage Subscription", style = MaterialTheme.typography.titleMedium)
                            Text("Compare Free vs Premium limits", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    StatusPill("View", color = AccentPurpleSoft)
                }
            }
        }
        item {
            Text("Coming Soon Modules", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ComingSoonFeature.entries.forEach { module ->
                    GlassCard(onClick = { onOpenComingSoon(module) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.AutoAwesome, null, tint = AccentCyanBright)
                                Spacer(Modifier.width(10.dp))
                                Text(module.title, style = MaterialTheme.typography.titleMedium)
                            }
                            StatusPill(module.badge, color = StatusWarning)
                        }
                    }
                }
            }
        }
        item {
            GlassCard {
                Text("Compliance & Honesty", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "• Zero AI provider keys or storage secrets are embedded in this APK.\n" +
                        "• Social downloads permit official APIs and authorized media only.\n" +
                        "• Unconfigured AI providers always display honest error messages.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        item {
            SecondaryOutlineButton(
                text = "Sign Out",
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// Screen 21: Coming Soon Feature Detail Page
@Composable
fun ComingSoonDetailScreen(
    feature: ComingSoonFeature,
    onBack: () -> Unit
) {
    var notifyMe by rememberSaveable(feature.name) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
    ) {
        TopBarWithBack(
            title = feature.title,
            subtitle = feature.badge,
            onBack = onBack
        )
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                GlassCard(selected = true) {
                    StatusPill("Future Premium Module · Not Implemented in v1", color = StatusWarning)
                    Spacer(Modifier.height(12.dp))
                    Text(feature.tagline, style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(10.dp))
                    Text(feature.description, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                }
            }
            item {
                GlassCard {
                    Text("Planned Capabilities", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    feature.highlights.forEach { PlanBullet(it) }
                }
            }
            item {
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.NotificationsActive, null, tint = AccentCyanBright)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Notify me when available", style = MaterialTheme.typography.titleMedium)
                                Text("Local UI preference only in preview", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Switch(checked = notifyMe, onCheckedChange = { notifyMe = it })
                    }
                }
            }
            item {
                GradientPrimaryButton(
                    text = "Back to App",
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
