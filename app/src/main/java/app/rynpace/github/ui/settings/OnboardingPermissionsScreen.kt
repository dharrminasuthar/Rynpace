package app.rynpace.github.ui.settings

import androidx.compose.ui.graphics.luminance

import app.rynpace.github.ui.components.JourneyGroup
import app.rynpace.github.ui.components.JourneyRow
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.Restaurant
import app.rynpace.github.ui.theme.PlasmaMagentaBright
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.sizeIn
import app.rynpace.github.ui.workout.isSystemReducedMotionEnabled
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.rynpace.github.R
import app.rynpace.github.ui.components.BoundedDrawableImage
import app.rynpace.github.data.ActivityLevel
import app.rynpace.github.data.BiologicalSex
import app.rynpace.github.data.CalculatedNutritionTargets
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.FitnessGoal
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.DarkCanvas
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroObsidianEnd
import app.rynpace.github.ui.theme.HeroObsidianMid
import app.rynpace.github.ui.theme.HeroObsidianStart
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.ObsidianDockBg
import app.rynpace.github.ui.theme.OnPlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaIce
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaMagentaFill
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily
import kotlin.math.roundToInt

enum class OnboardingGoal(
    val title: String,
    val subtitle: String,
    val strategyBadge: String,
    val fitnessGoal: FitnessGoal,
    val proteinPct: Int,
    val carbsPct: Int,
    val fatPct: Int,
    val defaultWeightDeltaKg: Double,
    val icon: ImageVector,
    val accent: Color
) {
    BUILD_MUSCLE(
        title = "Build Muscle",
        subtitle = "Lean surplus & progressive overload",
        strategyBadge = "+300 kcal • High Carbs",
        fitnessGoal = FitnessGoal.BULK,
        proteinPct = 30,
        carbsPct = 46,
        fatPct = 24,
        defaultWeightDeltaKg = 3.0,
        icon = Icons.Default.FitnessCenter,
        accent = PlasmaMagenta
    ),
    LOSE_FAT(
        title = "Lose Fat",
        subtitle = "High-protein caloric deficit",
        strategyBadge = "-400 kcal · High protein",
        fitnessGoal = FitnessGoal.CUT,
        proteinPct = 36,
        carbsPct = 38,
        fatPct = 26,
        defaultWeightDeltaKg = -4.0,
        icon = Icons.Default.LocalFireDepartment,
        accent = PlasmaIce
    ),
    GET_STRONGER(
        title = "Get Stronger",
        subtitle = "PR power & recovery fueling",
        strategyBadge = "Power TDEE · Balanced",
        fitnessGoal = FitnessGoal.MAINTAIN,
        proteinPct = 32,
        carbsPct = 44,
        fatPct = 24,
        defaultWeightDeltaKg = 0.0,
        icon = Icons.Default.Bolt,
        accent = HydrationSky
    ),
    DAILY_WELLNESS(
        title = "Stay Active",
        subtitle = "Sustained energy & daily habits",
        strategyBadge = "Balanced · Habit Focus",
        fitnessGoal = FitnessGoal.MAINTAIN,
        proteinPct = 28,
        carbsPct = 46,
        fatPct = 26,
        defaultWeightDeltaKg = 0.0,
        icon = Icons.Default.Favorite,
        accent = ProteinEmerald
    )
}

data class OnboardingResult(
    val goal: OnboardingGoal,
    val useImperial: Boolean,
    val avatarGender: AvatarGender,
    val biologicalSex: BiologicalSex,
    val ageYears: Int,
    val heightCm: Double,
    val weightKg: Double,
    val goalWeightKg: Double?,
    val activityLevel: ActivityLevel,
    val themeMode: ThemeMode,
    val dynamicColorEnabled: Boolean,
    val targets: CalculatedNutritionTargets,
    val skippedProfile: Boolean = false,
    val starter: StarterLayout? = null,
    val confirmedWeightKg: Boolean = false,
    val firstAction: FirstAction = FirstAction.EXPLORE,
    val trainingEnvironment: app.rynpace.github.data.TrainingEnvironment = app.rynpace.github.data.TrainingEnvironment.FULL_GYM,
    val daysPerWeek: Int = 4,
    val dietStyle: app.rynpace.github.data.DietStyle = app.rynpace.github.data.DietStyle.BALANCED,
    val promptedPermissions: Boolean = false
)

fun requiredRuntimePermissions(): List<String> {
    val perms = mutableListOf(Manifest.permission.CAMERA)
    perms.add(Manifest.permission.ACTIVITY_RECOGNITION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        perms.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    return perms
}

fun isPermissionGranted(context: Context, permission: String): Boolean {
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

enum class FirstAction { MEAL, WORKOUT, CHECK_IN, EXPLORE }

private const val TOTAL_WIZARD_STEPS = 4

@Composable
fun OnboardingPermissionsScreen(
    initialThemeMode: ThemeMode = ThemeMode.DARK,
    initialDynamicColor: Boolean = false,
    initialStartInWizardStep: Int? = null,
    onFinishOnboarding: (OnboardingResult) -> Unit
) {
    val context = LocalContext.current
    val reducedMotion = isSystemReducedMotionEnabled(context)
    val scrollPage = useScrollingWizard()
    val pageScroll = rememberScrollState()
    var settingGoal by rememberSaveable { mutableStateOf(initialStartInWizardStep != null) }
    var pendingQuickAction by rememberSaveable { mutableStateOf<FirstAction?>(null) }
    var step by rememberSaveable { mutableIntStateOf(initialStartInWizardStep ?: 0) }
    LaunchedEffect(step) { pageScroll.scrollTo(0) }
    var starter by rememberSaveable { mutableStateOf<StarterLayout?>(null) }
    var selectedGoal by rememberSaveable { mutableStateOf(OnboardingGoal.BUILD_MUSCLE) }
    var useImperial by rememberSaveable { mutableStateOf(false) }
    var biologicalSex by rememberSaveable { mutableStateOf(BiologicalSex.MALE) }
    var ageYears by rememberSaveable { mutableIntStateOf(28) }
    var heightCm by rememberSaveable { mutableDoubleStateOf(175.0) }
    var weightKg by rememberSaveable { mutableDoubleStateOf(74.0) }
    var goalWeightKg by rememberSaveable { mutableDoubleStateOf(77.0) }
    var goalWeightEditedManually by rememberSaveable { mutableStateOf(false) }
    var activityLevel by rememberSaveable { mutableStateOf(ActivityLevel.MODERATE) }
    var selectedThemeMode by rememberSaveable { mutableStateOf(initialThemeMode) }
    var dynamicColorEnabled by rememberSaveable { mutableStateOf(initialDynamicColor) }
    var trainingEnvironment by rememberSaveable { mutableStateOf(app.rynpace.github.data.TrainingEnvironment.FULL_GYM) }
    var daysPerWeek by rememberSaveable { mutableIntStateOf(4) }
    var dietStyle by rememberSaveable { mutableStateOf(app.rynpace.github.data.DietStyle.BALANCED) }
    var recordWeight by rememberSaveable(step) { mutableStateOf(false) }

    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val resolvedDarkTheme = when (selectedThemeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    val liveTargets = remember(weightKg, heightCm, ageYears, biologicalSex, activityLevel, selectedGoal) {
        CoreMetricDomain.calculateTargets(
            weightKg = weightKg,
            heightCm = heightCm,
            ageYears = ageYears,
            sex = biologicalSex,
            activity = activityLevel,
            goal = selectedGoal.fitnessGoal,
            proteinPct = selectedGoal.proteinPct,
            carbsPct = selectedGoal.carbsPct,
            fatPct = selectedGoal.fatPct
        )
    }

    val liveUnifiedPlan = remember(selectedGoal, trainingEnvironment, daysPerWeek, dietStyle, liveTargets) {
        app.rynpace.github.data.UnifiedPlanBuilder.build(
            app.rynpace.github.data.UnifiedPlanSpec(
                goal = selectedGoal.fitnessGoal,
                environment = trainingEnvironment,
                daysPerWeek = daysPerWeek,
                dietStyle = dietStyle,
                targets = liveTargets
            )
        )
    }

    fun buildResult(promptedPermissions: Boolean = false): OnboardingResult {
        val avatarGender = if (biologicalSex == BiologicalSex.FEMALE) AvatarGender.FEMALE else AvatarGender.MALE
        return OnboardingResult(
            starter = starter,
            goal = selectedGoal,
            useImperial = useImperial,
            avatarGender = avatarGender,
            biologicalSex = biologicalSex,
            ageYears = ageYears,
            heightCm = heightCm,
            weightKg = weightKg,
            goalWeightKg = goalWeightKg.takeIf { it > 20.0 },
            activityLevel = activityLevel,
            themeMode = selectedThemeMode,
            dynamicColorEnabled = dynamicColorEnabled,
            targets = liveTargets,
            skippedProfile = false,
            confirmedWeightKg = recordWeight,
            trainingEnvironment = trainingEnvironment,
            daysPerWeek = daysPerWeek,
            dietStyle = dietStyle,
            promptedPermissions = promptedPermissions
        )
    }

    fun buildSkipResult(promptedPermissions: Boolean = false): OnboardingResult {
        return OnboardingResult(
            starter = starter,
            goal = selectedGoal,
            useImperial = useImperial,
            avatarGender = AvatarGender.MALE,
            biologicalSex = biologicalSex,
            ageYears = ageYears,
            heightCm = heightCm,
            weightKg = weightKg,
            goalWeightKg = null,
            activityLevel = activityLevel,
            themeMode = selectedThemeMode,
            dynamicColorEnabled = dynamicColorEnabled,
            targets = liveTargets,
            skippedProfile = true,
            confirmedWeightKg = false,
            trainingEnvironment = trainingEnvironment,
            daysPerWeek = daysPerWeek,
            dietStyle = dietStyle,
            promptedPermissions = promptedPermissions
        )
    }

    val permissionsList = remember { requiredRuntimePermissions() }
    var permissionRefreshTick by remember { mutableIntStateOf(0) }
    val permissionResults = remember(permissionsList, permissionRefreshTick) {
        permissionsList.associateWith { isPermissionGranted(context, it) }
    }
    var pendingFinishAfterPermissions by remember { mutableStateOf<OnboardingResult?>(null) }

    val multiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        results.forEach { (perm, granted) ->
            app.rynpace.github.ui.components.PermissionPromptHelper.recordPromptResult(context, perm, granted)
        }
        permissionRefreshTick++
        val pending = pendingFinishAfterPermissions
        pendingFinishAfterPermissions = null
        if (pending != null) {
            onFinishOnboarding(pending)
        }
    }
    var pendingSinglePermission by remember { mutableStateOf<String?>(null) }
    val singlePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        pendingSinglePermission?.let { perm ->
            app.rynpace.github.ui.components.PermissionPromptHelper.recordPromptResult(context, perm, granted)
        }
        pendingSinglePermission = null
        permissionRefreshTick++
    }
    val launchSinglePermission: (String) -> Unit = { perm ->
        pendingSinglePermission = perm
        runCatching { singlePermissionLauncher.launch(perm) }.onFailure {
            pendingSinglePermission = null
        }
    }

    val hcManager = remember(context) { app.rynpace.github.data.platform.HealthConnectManager(context) }
    val hcContract = remember { app.rynpace.github.data.platform.SafeHealthConnectPermissionContract() }
    var healthConnectConnected by remember { mutableStateOf(false) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                permissionRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(permissionRefreshTick) {
        runCatching { hcManager.getGrantedPermissions().isNotEmpty() }
            .onSuccess { granted -> healthConnectConnected = granted }
    }
    val hcLauncher = rememberLauncherForActivityResult(contract = hcContract) { granted ->
        healthConnectConnected = granted.isNotEmpty()
    }
    val requestHealthConnect: () -> Unit = {
        val perms = hcManager.readPermissions
        if (hcManager.checkAvailability() == app.rynpace.github.data.platform.HealthConnectAvailability.AVAILABLE &&
            hcContract.canResolvePermissionActivity(context, perms)
        ) {
            runCatching { hcLauncher.launch(perms) }.onFailure {
                runCatching {
                    context.startActivity(app.rynpace.github.data.platform.HealthConnectManager.createManageSettingsIntent(context))
                }
            }
        } else {
            runCatching {
                context.startActivity(app.rynpace.github.data.platform.HealthConnectManager.createManageSettingsIntent(context))
            }
        }
    }

    fun launchPermissionsThenFinish(targetResult: OnboardingResult) {
        val missing = permissionsList.filter { permissionResults[it] != true }
        if (missing.isEmpty()) {
            onFinishOnboarding(targetResult)
        } else {
            pendingFinishAfterPermissions = targetResult
            runCatching {
                multiPermissionLauncher.launch(missing.toTypedArray())
            }.onFailure {
                pendingFinishAfterPermissions = null
                onFinishOnboarding(targetResult)
            }
        }
    }

    app.rynpace.github.ui.theme.CoreMetricTheme(
        darkTheme = resolvedDarkTheme,
        dynamicColor = dynamicColorEnabled
    ) {
        val quickAction = pendingQuickAction
        if (quickAction != null) {
            BackHandler { pendingQuickAction = null }
            QuickDeviceAccessStep(
                permissionResults = permissionResults,
                healthConnectConnected = healthConnectConnected,
                onRequestSinglePermission = launchSinglePermission,
                onRequestHealthConnect = requestHealthConnect,
                onAllowAndContinue = {
                    launchPermissionsThenFinish(
                        buildSkipResult(promptedPermissions = true).copy(firstAction = quickAction)
                    )
                },
                onContinueWithoutPermissions = {
                    onFinishOnboarding(
                        buildSkipResult(promptedPermissions = true).copy(firstAction = quickAction)
                    )
                },
                onBack = { pendingQuickAction = null }
            )
            return@CoreMetricTheme
        }

        if (!settingGoal) {
            WelcomeTasks(
                begin = { action ->
                    val hasMissing = permissionsList.any { permissionResults[it] != true }
                    if (hasMissing) {
                        pendingQuickAction = action
                    } else {
                        onFinishOnboarding(buildSkipResult(promptedPermissions = true).copy(firstAction = action))
                    }
                },
                setGoal = { settingGoal = true }
            )
            return@CoreMetricTheme
        }

        fun previous() { if (step > 0) step -= 1 else settingGoal = false }
        BackHandler { previous() }

        val colors = MaterialTheme.colorScheme
        val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
        val goalAccentInk = inks.accessibleInkFor(selectedGoal.accent)

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.background,
            contentColor = colors.onBackground
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(goalAccentInk.copy(alpha = 0.10f), Color.Transparent),
                                center = Offset(size.width * 0.85f, size.height * 0.08f),
                                radius = size.width * 0.72f
                            ),
                            radius = size.width * 0.72f,
                            center = Offset(size.width * 0.85f, size.height * 0.08f)
                        )
                    },
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                        .then(if (scrollPage) Modifier.verticalScroll(pageScroll) else Modifier)
                ) {
                    OnboardingProgressHeader(
                        currentStep = step,
                        totalSteps = TOTAL_WIZARD_STEPS,
                        accentColor = goalAccentInk,
                        onBack = ::previous,
                        onJumpToStep = { targetStep ->
                            if (targetStep < step) step = targetStep
                        },
                        onSkip = { onFinishOnboarding(buildSkipResult(promptedPermissions = false)) }
                    )

                    Box(
                        modifier = (if (scrollPage) Modifier else Modifier.weight(1f)).fillMaxWidth()
                    ) {
                        AnimatedContent(
                            targetState = step,
                            transitionSpec = {
                                if (reducedMotion) return@AnimatedContent androidx.compose.animation.EnterTransition.None
                                    .togetherWith(androidx.compose.animation.ExitTransition.None)
                                val forward = targetState > initialState
                                (slideInHorizontally(tween(240)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(220)))
                                    .togetherWith(
                                        slideOutHorizontally(tween(200)) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(160))
                                    )
                            },
                            label = "onboarding_step_transition"
                        ) { currentStep ->
                            when (currentStep) {
                                0 -> WelcomeGoalStep(
                                    selectedGoal = selectedGoal,
                                    onSelectGoal = { newGoal ->
                                        selectedGoal = newGoal
                                        if (!goalWeightEditedManually) {
                                            goalWeightKg = (weightKg + newGoal.defaultWeightDeltaKg).coerceIn(38.0, 170.0)
                                        }
                                    }
                                )

                                1 -> BiometricSetupStep(
                                    useImperial = useImperial,
                                    biologicalSex = biologicalSex,
                                    ageYears = ageYears,
                                    heightCm = heightCm,
                                    weightKg = weightKg,
                                    goalWeightKg = goalWeightKg,
                                    activityLevel = activityLevel,
                                    liveTargets = liveTargets,
                                    onSelectImperial = { useImperial = it },
                                    onSelectSex = { biologicalSex = it },
                                    onAgeChange = { ageYears = it },
                                    onHeightCmChange = { heightCm = it },
                                    onWeightKgChange = { newWeight ->
                                        weightKg = newWeight
                                        if (!goalWeightEditedManually) {
                                            goalWeightKg = (newWeight + selectedGoal.defaultWeightDeltaKg).coerceIn(38.0, 170.0)
                                        }
                                    },
                                    onGoalWeightKgChange = { newGoalWeight ->
                                        goalWeightEditedManually = true
                                        goalWeightKg = newGoalWeight
                                    },
                                    onSelectActivity = { activityLevel = it }
                                )

                                2 -> StarterPlanBuilderStep(
                                    environment = trainingEnvironment,
                                    daysPerWeek = daysPerWeek,
                                    dietStyle = dietStyle,
                                    plan = liveUnifiedPlan,
                                    selectedThemeMode = selectedThemeMode,
                                    dynamicColorEnabled = dynamicColorEnabled,
                                    onSelectEnvironment = { trainingEnvironment = it },
                                    onSelectDays = { daysPerWeek = it },
                                    onSelectDiet = { dietStyle = it },
                                    onSelectThemeMode = { selectedThemeMode = it },
                                    onToggleDynamicColor = { dynamicColorEnabled = it }
                                )

                                else -> SmartAccessStep(
                                    result = buildResult(promptedPermissions = true),
                                    plan = liveUnifiedPlan,
                                    permissionResults = permissionResults,
                                    healthConnectConnected = healthConnectConnected,
                                    onRequestAllPermissions = {
                                        val missing = permissionsList.filter { permissionResults[it] != true }
                                        if (missing.isNotEmpty()) {
                                            runCatching { multiPermissionLauncher.launch(missing.toTypedArray()) }
                                        }
                                    },
                                    onRequestSinglePermission = launchSinglePermission,
                                    onRequestHealthConnect = requestHealthConnect,
                                    recordWeight = recordWeight,
                                    setRecordWeight = { recordWeight = it }
                                )
                            }
                        }
                    }

                    // Bottom Primary CTA Bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (step < TOTAL_WIZARD_STEPS - 1) {
                            val ctaLabel = when (step) {
                                0 -> stringResource(R.string.ux_to_body)
                                1 -> stringResource(R.string.onboarding_step2_cta)
                                else -> "Permissions & Launch"
                            }
                            Surface(
                                onClick = { step += 1 },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .testTag("onboarding_next_button"),
                                shape = RoundedCornerShape(999.dp),
                                color = colors.primary
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = ctaLabel,
                                        modifier = Modifier.weight(1f, fill = false),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = colors.onPrimary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = colors.onPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        } else {
                            val allGranted = permissionResults.values.all { it }
                            val primaryLabel = if (allGranted) {
                                stringResource(R.string.ux_apply)
                            } else {
                                "Allow Permissions & Start"
                            }
                            Surface(
                                onClick = { launchPermissionsThenFinish(buildResult(promptedPermissions = true)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .testTag("onboarding_allow_and_finish_button"),
                                shape = RoundedCornerShape(999.dp),
                                color = colors.primary
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = primaryLabel,
                                        modifier = Modifier.weight(1f, fill = false),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = colors.onPrimary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = colors.onPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Surface(
                                onClick = { onFinishOnboarding(buildResult(promptedPermissions = true)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("onboarding_start_without_perms_button"),
                                shape = RoundedCornerShape(999.dp),
                                color = colors.surfaceContainer,
                                border = BorderStroke(1.dp, colors.outlineVariant)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (allGranted) "Start Rynpace" else "Continue without permissions",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickDeviceAccessStep(
    permissionResults: Map<String, Boolean>,
    healthConnectConnected: Boolean,
    onRequestSinglePermission: (String) -> Unit,
    onRequestHealthConnect: () -> Unit,
    onAllowAndContinue: () -> Unit,
    onContinueWithoutPermissions: () -> Unit,
    onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.background,
        contentColor = colors.onBackground
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.onBackground
                        )
                    }
                    Text(
                        text = "Device access",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onBackground
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Enable sensors & alerts",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.onBackground
                    )
                    Text(
                        text = "Grant access once for barcode scanning, automatic step counting, rest timer alerts, and Health Connect vitals.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }

                DevicePermissionsAndHealthCard(
                    permissionResults = permissionResults,
                    healthConnectConnected = healthConnectConnected,
                    onRequestAllPermissions = null,
                    onRequestSinglePermission = onRequestSinglePermission,
                    onRequestHealthConnect = onRequestHealthConnect
                )

                Spacer(Modifier.weight(1f))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = onAllowAndContinue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("onboarding_quick_allow_permissions_button"),
                        shape = RoundedCornerShape(999.dp),
                        color = colors.primary
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Allow Permissions & Continue",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.onPrimary
                            )
                        }
                    }
                    Surface(
                        onClick = onContinueWithoutPermissions,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("onboarding_quick_skip_permissions_button"),
                        shape = RoundedCornerShape(999.dp),
                        color = colors.surfaceContainer,
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Continue without permissions",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingProgressHeader(
    currentStep: Int,
    totalSteps: Int,
    accentColor: Color,
    onBack: () -> Unit,
    onJumpToStep: (Int) -> Unit,
    onSkip: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val reducedMotion = isSystemReducedMotionEnabled(LocalContext.current)
    val targetFraction = ((currentStep + 1).toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessLow
        ),
        label = "onboarding_completion_fraction"
    )
    val animatedPercent by animateIntAsState(
        targetValue = (targetFraction * 100f).roundToInt(),
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 280),
        label = "onboarding_completion_percent"
    )
    val stepTitle = when (currentStep) {
        0 -> stringResource(R.string.ux_optional)
        1 -> "Body Metrics"
        2 -> "Plan & Appearance"
        else -> "Permissions & Launch"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp).testTag("onboarding_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Previous step",
                    tint = colors.onBackground
                )
            }

            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("onboarding_skip_button")
            ) {
                Text(
                    text = "Skip",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurfaceVariant
                )
            }
        }

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier.testTag("onboarding_step_dots"),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(totalSteps) { index ->
                    val isActive = index == currentStep
                    val isCompleted = index < currentStep
                    val dotWidth by animateDpAsState(
                        targetValue = when {
                            isActive -> 28.dp
                            isCompleted -> 10.dp
                            else -> 8.dp
                        },
                        animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else spring(
                            dampingRatio = 0.72f,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        label = "step_dot_width_$index"
                    )
                    val dotColor by animateColorAsState(
                        targetValue = when {
                            isActive -> colors.primary
                            isCompleted -> colors.primary.copy(alpha = 0.55f)
                            else -> colors.outlineVariant
                        },
                        animationSpec = tween(if (reducedMotion) 0 else 220),
                        label = "step_dot_color_$index"
                    )

                    val stepStateLabel = when {
                        isActive -> "Step ${index + 1} of $totalSteps, current"
                        isCompleted -> "Step ${index + 1} of $totalSteps, completed"
                        else -> "Step ${index + 1} of $totalSteps, upcoming"
                    }
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .then(
                                if (isCompleted) {
                                    Modifier.clickable(
                                        role = Role.Button,
                                        onClickLabel = "Go to step ${index + 1}"
                                    ) { onJumpToStep(index) }
                                } else {
                                    Modifier
                                }
                            )
                            .semantics(mergeDescendants = true) {
                                contentDescription = stepStateLabel
                            }
                            .testTag("onboarding_step_dot_$index"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(dotWidth)
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(dotColor)
                                .clearAndSetSemantics {}
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Step ${currentStep + 1} of $totalSteps · $stepTitle",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f).semantics { heading(); liveRegion = LiveRegionMode.Polite }
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colors.primaryContainer,
                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.28f))
                ) {
                    Text(
                        text = "$animatedPercent% complete",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = TelemetryMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        color = colors.onPrimaryContainer,
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .testTag("onboarding_progress_percent")
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.surfaceContainerHighest)
                    .testTag("onboarding_progress_bar")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress)
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(accentColor, colors.primary)
                            )
                        )
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun WelcomeTasks(begin: (FirstAction) -> Unit, setGoal: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 236.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(DarkCanvas)
                ) {
                    BoundedDrawableImage(
                        R.drawable.rynpace_train,
                        null,
                        Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0x88090A0E), Color(0xCC090A0E), Color(0xF8090A0E))
                                )
                            )
                    )
                    Column(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        app.rynpace.github.ui.components.RynpaceBrand(ink = HeroTextPrimary)
                        Text(
                            stringResource(R.string.ux_begin),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = HeroTextPrimary
                        )
                        Text(
                            stringResource(R.string.ux_start_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = HeroTextSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                R.string.onboarding_pill_3d,
                                R.string.onboarding_pill_plan,
                                R.string.onboarding_pill_private
                            ).forEach { pillRes ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = ObsidianDockBg.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, HeroBorderRim)
                                ) {
                                    Text(
                                        text = stringResource(pillRes),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = HeroTextPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Surface(
                    onClick = setGoal,
                    color = colors.primary,
                    contentColor = colors.onPrimary,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("choose_goal")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_hero_cta),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = colors.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.onboarding_quick_jump_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val quickActions = listOf(
                            Triple(Icons.Default.FitnessCenter, R.string.ux_train_intro, FirstAction.WORKOUT),
                            Triple(Icons.Default.Restaurant, R.string.ux_food, FirstAction.MEAL),
                            Triple(Icons.Default.Favorite, R.string.ux_check, FirstAction.CHECK_IN),
                            Triple(Icons.Default.Adjust, R.string.ux_explore, FirstAction.EXPLORE)
                        )
                        quickActions.forEach { (icon, labelRes, action) ->
                            Surface(
                                onClick = { begin(action) },
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceContainer,
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("first_${action.name}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(icon, null, tint = colors.primary, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = stringResource(labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    stringResource(R.string.ux_intro_privacy),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun WelcomeGoalStep(selectedGoal: OnboardingGoal, onSelectGoal: (OnboardingGoal) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxSize()
            .then(if (useScrollingWizard()) Modifier else Modifier.verticalScroll(rememberScrollState()))
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "What's your primary goal?",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.onBackground
            )
            Text(
                text = "Next, we'll pair this with your body metrics to build your custom nutrition and training baseline.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }

        val goals = OnboardingGoal.entries
        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GoalTileCard(
                    goal = goals[0],
                    selected = selectedGoal == goals[0],
                    onClick = { onSelectGoal(goals[0]) },
                    modifier = Modifier.weight(1f)
                )
                GoalTileCard(
                    goal = goals[1],
                    selected = selectedGoal == goals[1],
                    onClick = { onSelectGoal(goals[1]) },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GoalTileCard(
                    goal = goals[2],
                    selected = selectedGoal == goals[2],
                    onClick = { onSelectGoal(goals[2]) },
                    modifier = Modifier.weight(1f)
                )
                GoalTileCard(
                    goal = goals[3],
                    selected = selectedGoal == goals[3],
                    onClick = { onSelectGoal(goals[3]) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun GoalTileCard(
    goal: OnboardingGoal,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val goalInk = app.rynpace.github.ui.theme.RynpaceTheme.colors.accessibleInkFor(goal.accent)
    Surface(
        modifier = modifier
            .heightIn(min = 132.dp)
            .clip(RoundedCornerShape(22.dp))
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton
            )
            .testTag("onboarding_goal_${goal.name.lowercase()}"),
        shape = RoundedCornerShape(22.dp),
        color = if (selected) colors.surfaceContainerHigh else colors.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) goalInk else colors.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(goalInk.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = goal.icon,
                        contentDescription = null,
                        tint = goalInk,
                        modifier = Modifier.size(19.dp)
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Selected",
                        tint = goalInk,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = goal.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface
                )
                Text(
                    text = goal.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = goalInk.copy(alpha = 0.12f)
            ) {
                Text(
                    text = goal.strategyBadge,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp
                    ),
                    color = goalInk,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun StarterPlanBuilderStep(
    environment: app.rynpace.github.data.TrainingEnvironment,
    daysPerWeek: Int,
    dietStyle: app.rynpace.github.data.DietStyle,
    plan: app.rynpace.github.data.GeneratedUnifiedPlan,
    selectedThemeMode: ThemeMode,
    dynamicColorEnabled: Boolean,
    onSelectEnvironment: (app.rynpace.github.data.TrainingEnvironment) -> Unit,
    onSelectDays: (Int) -> Unit,
    onSelectDiet: (app.rynpace.github.data.DietStyle) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.45f
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (useScrollingWizard()) Modifier else Modifier.verticalScroll(rememberScrollState()))
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Workout & meal plan",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.primary
            )
            Text(
                text = stringResource(R.string.onboarding_plan_title),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onBackground
            )
            Text(
                text = stringResource(R.string.onboarding_plan_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
        InlineAppearanceSelector(
            selectedThemeMode = selectedThemeMode,
            dynamicColorEnabled = dynamicColorEnabled,
            onSelectThemeMode = onSelectThemeMode,
            onToggleDynamicColor = onToggleDynamicColor
        )
        UnifiedPlanConfigurator(
            environment = environment,
            daysPerWeek = daysPerWeek,
            dietStyle = dietStyle,
            plan = plan,
            onSelectEnvironment = onSelectEnvironment,
            onSelectDays = onSelectDays,
            onSelectDiet = onSelectDiet,
            darkSurface = isDark
        )
    }
}

@Composable
private fun DevicePermissionsAndHealthCard(
    permissionResults: Map<String, Boolean>,
    healthConnectConnected: Boolean,
    onRequestAllPermissions: (() -> Unit)?,
    onRequestSinglePermission: (String) -> Unit,
    onRequestHealthConnect: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.onboarding_jit_permissions_title),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.primary,
                modifier = Modifier.testTag("onboarding_jit_permissions_note")
            )
            val allGranted = permissionResults.values.all { it }
            if (!allGranted && onRequestAllPermissions != null) {
                Surface(
                    onClick = onRequestAllPermissions,
                    shape = RoundedCornerShape(14.dp),
                    color = colors.primaryContainer,
                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("onboarding_grant_permissions_button")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_grant_all_perms),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.onPrimaryContainer
                        )
                    }
                }
            } else if (allGranted) {
                Text(
                    text = stringResource(R.string.onboarding_all_perms_granted),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = inks.proteinInk
                )
            }
            PermissionExplainerRow(
                icon = Icons.Default.CameraAlt,
                title = "Camera (barcode scanner)",
                description = "Scan packaged food barcodes in one tap.",
                granted = permissionResults[Manifest.permission.CAMERA] == true,
                onAllow = { onRequestSinglePermission(Manifest.permission.CAMERA) }
            )
            PermissionExplainerRow(
                icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                title = "Activity sensor (live steps)",
                description = "Count daily steps automatically in the background.",
                granted = permissionResults[Manifest.permission.ACTIVITY_RECOGNITION] == true,
                onAllow = { onRequestSinglePermission(Manifest.permission.ACTIVITY_RECOGNITION) }
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PermissionExplainerRow(
                    icon = Icons.Default.NotificationsActive,
                    title = "Notifications (timers & reminders)",
                    description = "Rest timer finish alerts and hydration or meal nudges.",
                    granted = permissionResults[Manifest.permission.POST_NOTIFICATIONS] == true,
                    onAllow = { onRequestSinglePermission(Manifest.permission.POST_NOTIFICATIONS) }
                )
            }
            PermissionExplainerRow(
                icon = Icons.Default.Favorite,
                title = "Health Connect (sleep, pulse & weight)",
                description = "Sync sleep, resting heart rate, steps, and weight from wearables.",
                granted = healthConnectConnected,
                actionLabel = "Connect",
                onAllow = onRequestHealthConnect
            )
            Text(
                text = androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.privacy_onboarding_disclosure),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.testTag("onboarding_privacy_disclosure")
            )
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SmartAccessStep(
    result: OnboardingResult,
    plan: app.rynpace.github.data.GeneratedUnifiedPlan,
    permissionResults: Map<String, Boolean>,
    healthConnectConnected: Boolean,
    onRequestAllPermissions: () -> Unit,
    onRequestSinglePermission: (String) -> Unit,
    onRequestHealthConnect: () -> Unit,
    recordWeight: Boolean,
    setRecordWeight: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    val goalInk = inks.accessibleInkFor(result.goal.accent)
    val weightUnit = if (result.useImperial) WeightUnit.LB else WeightUnit.KG
    val waterUnit = if (result.useImperial) WaterUnit.OZ else WaterUnit.ML
    val heightSummary = if (result.useImperial) {
        val totalInches = (result.heightCm / 2.54).roundToInt()
        "${totalInches / 12}'${totalInches % 12}\""
    } else {
        "${result.heightCm.roundToInt()} cm"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (useScrollingWizard()) Modifier else Modifier.verticalScroll(rememberScrollState()))
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Permissions & launch",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.primary
            )
            Text(
                text = "Enable sensors & review plan",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onBackground
            )
            Text(
                text = "Allow camera, live steps, alerts, and Health Connect now so every tracker works on first tap.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }

        // 1. ABOVE-THE-FOLD Permissions & Health Connect Card (first card on Step 4)
        DevicePermissionsAndHealthCard(
            permissionResults = permissionResults,
            healthConnectConnected = healthConnectConnected,
            onRequestAllPermissions = onRequestAllPermissions,
            onRequestSinglePermission = onRequestSinglePermission,
            onRequestHealthConnect = onRequestHealthConnect
        )

        // 2. Personalized Launch Blueprint Summary Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("onboarding_launch_summary_card"),
            shape = RoundedCornerShape(22.dp),
            color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, goalInk.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = result.goal.title,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = goalInk
                        )
                        Text(
                            text = "${result.targets.targetCalories} kcal / day",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = TelemetryMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = colors.onSurface
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(goalInk.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = result.goal.icon,
                            contentDescription = null,
                            tint = goalInk,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryMetricBadge("Protein", "${result.targets.proteinG}g", inks.proteinInk, Modifier.widthIn(min = 88.dp))
                    SummaryMetricBadge("Carbs", "${result.targets.carbsG}g", inks.carbsInk, Modifier.widthIn(min = 88.dp))
                    SummaryMetricBadge("Fat", "${result.targets.fatG}g", inks.fatInk, Modifier.widthIn(min = 88.dp))
                    SummaryMetricBadge(
                        "Water",
                        UnitFormatters.formatWater(result.targets.waterMl, waterUnit),
                        inks.hydrationInk,
                        Modifier.widthIn(min = 88.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = plan.splitName,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface
                        )
                        Text(
                            text = "${plan.dietStyle.label} meal plan · ${plan.mealSlots.size} daily meals (~${plan.totalMealCalories} kcal, ${plan.totalMealProteinG}g protein)",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }
        }

        val values = listOf(
            result.goal.title,
            "${result.biologicalSex.name.lowercase().replaceFirstChar { it.uppercase() }} · ${result.ageYears} yrs",
            heightSummary,
            UnitFormatters.formatWeight(result.weightKg, weightUnit, decimals = 1),
            result.activityLevel.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            stringResource(R.string.ux_confirm_goal) + " · " +
                (result.goalWeightKg?.let { UnitFormatters.formatWeight(it, weightUnit, decimals = 1) } ?: "—")
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.ux_planning), color = colors.onSurface, style = MaterialTheme.typography.titleSmall)
            Text(
                text = values.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.testTag("onboarding_profile_summary_text")
            )
            ConfirmationRow(stringResource(R.string.ux_baseline), recordWeight, "confirm_baseline") {
                setRecordWeight(!recordWeight)
            }
        }
    }
}

@Composable
private fun SummaryMetricBadge(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = TelemetryMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PermissionExplainerRow(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String? = null,
    onAllow: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
        if (granted) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = stringResource(R.string.onboarding_perm_granted_badge),
                tint = inks.proteinInk,
                modifier = Modifier.size(20.dp)
            )
        } else if (onAllow != null) {
            Surface(
                onClick = onAllow,
                shape = RoundedCornerShape(999.dp),
                color = colors.primaryContainer,
                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.38f)),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = actionLabel ?: stringResource(R.string.onboarding_allow_single_perm),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
internal fun useScrollingWizard(): Boolean =
    LocalDensity.current.fontScale >= 1.3f || LocalWindowInfo.current.containerSize.height <= with(LocalDensity.current) { 400.dp.roundToPx() }

@Composable
private fun ConfirmationRow(label: String, checked: Boolean, tag: String, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(tag)
            .toggleable(checked, role = androidx.compose.ui.semantics.Role.Checkbox) { toggle() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.Checkbox(checked, onCheckedChange = null)
        Text(label, Modifier.padding(start = 10.dp), color = colors.onSurface)
    }
}
