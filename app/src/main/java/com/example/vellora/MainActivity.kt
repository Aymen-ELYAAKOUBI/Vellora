package com.example.vellora

import android.Manifest
import android.content.Intent
import android.animation.ObjectAnimator
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextWatcher
import android.text.Editable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.formatter.IAxisValueFormatter
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max

class MainActivity : AppCompatActivity() {
    private val databaseExecutor = Executors.newSingleThreadExecutor()
    private lateinit var dao: HydrationDao
    private lateinit var contentContainer: ViewGroup
    private lateinit var toolbar: View
    private lateinit var toolbarTitle: TextView
    private lateinit var settingsButton: ImageButton
    private lateinit var bottomNavigation: BottomNavigationView
    private var latestInsets: WindowInsetsCompat? = null
    private var profile: UserProfile? = null
    private var selectedTab = R.id.nav_dashboard
    private var onboardingPage = 0
    private var signupMode = true
    private var selectedBirthDate: LocalDate? = null
    private var loadingAnimator: ObjectAnimator? = null
    private var settingsScreenVisible = false
    private var transitionOffset = 0f
    private var swipeStartX = 0f
    private var swipeStartY = 0f

    private val profilePhotoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val currentProfile = profile ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit {
                putString(profilePhotoKey(currentProfile.id), uri.toString())
            }
            if (selectedTab == R.id.nav_profile) renderProfile()
        } catch (_: SecurityException) {
            Toast.makeText(this, R.string.photo_access_error, Toast.LENGTH_LONG).show()
        }
    }

    private val aiPhotoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            activeAiSubmitPrompt?.invoke("Uploaded photo of PC component for diagnosis.")
        }
    }
    private var activeAiSubmitPrompt: ((String) -> Unit)? = null

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            updateReminderPreference(true)
        } else {
            Toast.makeText(this, R.string.notification_permission_needed, Toast.LENGTH_LONG).show()
            if (settingsScreenVisible) renderSettings() else renderProfile()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applySavedTheme()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val lightTheme = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK !=
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = lightTheme
            isAppearanceLightNavigationBars = lightTheme
        }
        val preferences = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
        if (preferences.contains(KEY_LANGUAGE) || preferences.contains(KEY_COUNTRY)) applyAppLocale()
        setContentView(R.layout.activity_main)

        val root = findViewById<View>(R.id.main)
        contentContainer = findViewById(R.id.content_container)
        toolbar = findViewById(R.id.toolbar)
        toolbarTitle = findViewById(R.id.toolbar_title)
        settingsButton = findViewById(R.id.toolbar_settings)
        bottomNavigation = findViewById(R.id.bottom_navigation)
        settingsButton.setOnClickListener { if (profile != null) renderSettings() }
        styleToolbar()
        dao = HydrationDatabase.getInstance(this).hydrationDao()

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            applyWindowInsets(insets)
            WindowInsetsCompat.CONSUMED
        }
        bottomNavigation.setOnItemSelectedListener { item ->
            openTab(item.itemId)
            true
        }

        setScreenChrome(showToolbar = false, showNavigation = false)
        showLoading()

        databaseExecutor.execute {
            val preferences = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
            val savedId = preferences.getInt(KEY_PROFILE_ID, -1)
            val savedProfile = if (savedId >= 0) dao.getProfileById(savedId) else dao.getProfile()
            runOnUiThread {
                profile = savedProfile
                when {
                    savedProfile != null && preferences.getBoolean(KEY_SESSION_ACTIVE, true) -> {
                        val restoredTab = savedInstanceState?.getInt(KEY_RESTORED_TAB, R.id.nav_dashboard)
                            ?: R.id.nav_dashboard
                        val restoreSettings = savedInstanceState?.getBoolean(KEY_RESTORED_SETTINGS, false) == true
                        openMainApp()
                        if (restoredTab != R.id.nav_dashboard) bottomNavigation.selectedItemId = restoredTab
                        if (restoreSettings) renderSettings()
                    }
                    !preferences.getBoolean(KEY_ONBOARDING_COMPLETE, false) -> showOnboardingPage()
                    else -> showAuth(signUp = savedProfile == null)
                }
            }
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            swipeStartX = event.x
            swipeStartY = event.y
        }
        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP && ::bottomNavigation.isInitialized &&
            bottomNavigation.visibility == View.VISIBLE && !settingsScreenVisible
        ) {
            val deltaX = event.x - swipeStartX
            val deltaY = event.y - swipeStartY
            if (kotlin.math.abs(deltaX) > dp(64) && kotlin.math.abs(deltaX) > kotlin.math.abs(deltaY) * 1.3f) {
                val tabs = listOf(R.id.nav_dashboard, R.id.nav_goals, R.id.nav_tips, R.id.nav_profile)
                val currentIndex = tabs.indexOf(selectedTab)
                val targetIndex = (currentIndex + if (deltaX < 0f) 1 else -1).coerceIn(tabs.indices)
                if (targetIndex != currentIndex) bottomNavigation.selectedItemId = tabs[targetIndex]
            }
        }
        return handled
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_RESTORED_TAB, selectedTab)
        outState.putBoolean(KEY_RESTORED_SETTINGS, settingsScreenVisible)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        loadingAnimator?.cancel()
        loadingAnimator = null
        databaseExecutor.shutdown()
        super.onDestroy()
    }

    private fun showOnboardingPage() {
        setScreenChrome(showToolbar = false, showNavigation = false)

        val titles = resources.getStringArray(R.array.onboarding_titles)
        val descriptions = resources.getStringArray(R.array.onboarding_descriptions)
        val page = onboardingPage.coerceIn(titles.indices)
        val (scroll, column) = createScrollColumn()
        column.gravity = Gravity.CENTER_HORIZONTAL

        addView(column, View(this), weight = 1f)
        addView(column, createLogo(), bottom = 8)
        addView(column, centeredText(titles[page], 28f, bold = true), bottom = 10)
        addView(column, centeredText(descriptions[page], 16f, color = mutedColor()), bottom = 18)
        addView(column, onboardingDots(page, titles.size), bottom = 8)
        addView(
            column,
            centeredText(getString(R.string.onboarding_page, page + 1, titles.size), 13f, color = mutedColor())
        )
        addView(column, View(this), weight = 1f)
        addView(column, primaryButton(if (page == titles.lastIndex) getString(R.string.get_started) else getString(R.string.next)) {
            if (page == titles.lastIndex) {
                completeOnboarding()
            } else {
                onboardingPage = page + 1
                showOnboardingPage()
            }
        })
        addView(column, textButton(getString(R.string.skip)) {
            completeOnboarding()
        }, top = 4)
        showContent(scroll)
    }

    private fun completeOnboarding() {
        getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit {
            putBoolean(KEY_ONBOARDING_COMPLETE, true)
        }
        showAuth(signUp = profile == null)
    }

    private fun showAuth(signUp: Boolean) {
        signupMode = signUp
        selectedBirthDate = null
        setScreenChrome(showToolbar = false, showNavigation = false)

        val (scroll, column) = createScrollColumn()
        column.gravity = Gravity.CENTER_HORIZONTAL
        addView(column, View(this), weight = 1f)
        addView(column, createLogo(), bottom = 4)
        addView(
            column,
            centeredText(getString(if (signupMode) R.string.create_account else R.string.welcome_back), 26f, true),
            bottom = 6
        )
        addView(
            column,
            centeredText(getString(R.string.local_account_note), 14f, color = mutedColor()),
            bottom = 20
        )

        val form = cardColumn()
        val nameInput = if (signupMode) {
            addTextInput(
                form,
                getString(R.string.name),
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_PERSON_NAME
            )
        } else {
            null
        }
        val emailInput = addTextInput(
            form,
            getString(R.string.email),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        )
        val birthDateButton = if (signupMode) {
            secondaryButton(getString(R.string.choose_birth_date)) {}.also { button ->
                button.setOnClickListener {
                    showBirthDatePicker { date ->
                        selectedBirthDate = date
                        button.text = getString(R.string.birth_date_value, formatDate(date))
                    }
                }
                addView(form, button, bottom = 12)
            }
        } else {
            null
        }
        val passwordInput = addTextInput(
            form,
            getString(R.string.password_hint),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        )
        passwordInput.imeOptions = EditorInfo.IME_ACTION_DONE
        passwordInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitAuthentication(nameInput, emailInput, passwordInput)
                true
            } else {
                false
            }
        }
        addView(form, primaryButton(getString(if (signupMode) R.string.create_account else R.string.sign_in)) {
            submitAuthentication(nameInput, emailInput, passwordInput)
        }, top = 4)
        addCard(column, form)
        addView(column, textButton(getString(if (signupMode) R.string.have_account else R.string.need_account)) {
            showAuth(signUp = !signupMode)
        }, top = 4)
        addView(column, textButton(getString(R.string.switch_account)) {
            openSavedAccounts()
        }, top = 2)
        addView(column, View(this), weight = 1f)
        birthDateButton?.contentDescription = getString(R.string.choose_birth_date)
        showContent(scroll)
    }

    private fun showBirthDatePicker(onSelected: (LocalDate) -> Unit) {
        val initialSelection = selectedBirthDate
            ?.atStartOfDay(ZoneOffset.UTC)
            ?.toInstant()
            ?.toEpochMilli()
            ?: MaterialDatePicker.todayInUtcMilliseconds()
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(getString(R.string.choose_birth_date))
            .setSelection(initialSelection)
            .build()
        picker.addOnPositiveButtonClickListener { selection ->
            onSelected(Instant.ofEpochMilli(selection).atZone(ZoneOffset.UTC).toLocalDate())
        }
        picker.show(supportFragmentManager, "birth-date")
    }

    private fun submitAuthentication(
        nameInput: TextInputEditText?,
        emailInput: TextInputEditText,
        passwordInput: TextInputEditText
    ) {
        val name = nameInput?.text?.toString()?.trim().orEmpty()
        val email = emailInput.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val password = passwordInput.text?.toString().orEmpty()
        if (signupMode && name.isBlank()) {
            nameInput?.let { setFieldError(it, getString(R.string.name_required)) }
            return
        }
        if (!EmailValidator.isValid(email)) {
            setFieldError(emailInput, getString(R.string.invalid_email))
            return
        }
        if (password.length < 8) {
            setFieldError(passwordInput, getString(R.string.password_too_short))
            return
        }

        if (signupMode) {
            val birthDate = selectedBirthDate
            if (birthDate == null) {
                Toast.makeText(this, R.string.birth_date_required, Toast.LENGTH_SHORT).show()
                return
            }
            if (!AgeValidator.isAdult(birthDate)) {
                Toast.makeText(this, R.string.must_be_adult, Toast.LENGTH_LONG).show()
                return
            }
            val salt = AccountSecurity.createSalt()
            val birthMillis = birthDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            databaseExecutor.execute {
                if (dao.getProfileByEmail(email) != null) {
                    runOnUiThread { setFieldError(emailInput, getString(R.string.email_already_registered)) }
                    return@execute
                }
                val newProfile = UserProfile(
                    name = name,
                    email = email,
                    birthDateMillis = birthMillis,
                    passwordSalt = salt,
                    passwordHash = AccountSecurity.hashPassword(password, salt)
                )
                val profileId = dao.saveProfile(newProfile).toInt()
                if (dao.getLatestGoal(profileId) == null) {
                    dao.insertGoal(GoalSnapshot(targetMl = DEFAULT_GOAL_ML, createdAt = System.currentTimeMillis(), userId = profileId))
                }
                runOnUiThread {
                    profile = newProfile.copy(id = profileId)
                    openMainApp()
                }
            }
        } else {
            databaseExecutor.execute {
                val savedProfile = dao.getProfileByEmail(email)
                val validProfile = savedProfile?.takeIf {
                    AccountSecurity.passwordMatches(password, it.passwordSalt, it.passwordHash)
                }
                runOnUiThread {
                    if (validProfile != null) {
                        profile = validProfile
                        openMainApp()
                    } else {
                        Toast.makeText(this, R.string.sign_in_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun openMainApp() {
        val currentProfile = profile ?: return
        getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit {
            putBoolean(KEY_SESSION_ACTIVE, true)
            putInt(KEY_PROFILE_ID, currentProfile.id)
        }
        setScreenChrome(showToolbar = true, showNavigation = true)
        val alreadyOnDashboard = bottomNavigation.selectedItemId == R.id.nav_dashboard
        bottomNavigation.selectedItemId = R.id.nav_dashboard
        if (alreadyOnDashboard) openTab(R.id.nav_dashboard)
    }

    private fun openTab(tabId: Int) {
        val tabOrder = listOf(R.id.nav_dashboard, R.id.nav_goals, R.id.nav_tips, R.id.nav_profile)
        val currentIndex = tabOrder.indexOf(selectedTab)
        val nextIndex = tabOrder.indexOf(tabId)
        if (currentIndex >= 0 && nextIndex >= 0 && nextIndex != currentIndex) {
            transitionOffset = if (nextIndex > currentIndex) 1f else -1f
        }
        settingsScreenVisible = false
        selectedTab = tabId
        toolbarTitle.text = getString(
            when (tabId) {
                R.id.nav_goals -> R.string.tab_goals
                R.id.nav_tips -> R.string.tab_tips
                R.id.nav_profile -> R.string.tab_profile
                else -> R.string.tab_dashboard
            }
        )
        when (tabId) {
            R.id.nav_goals -> renderGoals()
            R.id.nav_tips -> renderTips()
            R.id.nav_profile -> renderProfile()
            else -> renderDashboard()
        }
    }

    private fun renderDashboard() {
        showLoading()
        val todayStart = startOfDay(System.currentTimeMillis())
        val weekCalendar = Calendar.getInstance().apply {
            timeInMillis = todayStart
            add(Calendar.DAY_OF_YEAR, -6)
        }
        val weekStart = startOfDay(weekCalendar.timeInMillis)
        val userId = profile?.id ?: return
        databaseExecutor.execute {
            val todayEntries = dao.getEntriesBetween(userId, todayStart, endOfDay(todayStart))
            val weekEntries = dao.getEntriesSince(userId, weekStart)
            val target = dao.getLatestGoal(userId)?.targetMl ?: DEFAULT_GOAL_ML
            runOnUiThread {
                if (selectedTab != R.id.nav_dashboard || settingsScreenVisible || profile == null) return@runOnUiThread
                val todayTotal = todayEntries.sumOf { it.amountMl }
                val (scroll, column) = createScrollColumn()
                val currentProfile = profile ?: return@runOnUiThread
                addView(column, textView(getString(R.string.dashboard_greeting, currentProfile.name), 24f, true), bottom = 4)
                addView(column, textView(getString(R.string.today_label, formatDate(System.currentTimeMillis())), 14f, color = mutedColor()), bottom = 18)

                val summary = cardColumn(R.color.brand_blue_dark, R.color.brand_blue_dark)
                val heroText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                addView(heroText, textView(getString(R.string.consumed_today), 14f, color = getColor(R.color.hero_text)), bottom = 6)
                addView(heroText, textView(getString(R.string.amount_liters, formatLiters(todayTotal)), 34f, true, Color.WHITE), bottom = 8)
                addView(heroText, textView(getString(R.string.daily_goal_value, formatLiters(target)), 14f, color = getColor(R.color.hero_text)))
                val heroRow = horizontalRow()
                addView(heroRow, heroText, weight = 1f)
                addView(heroRow, createLogo(56))
                addView(summary, heroRow, bottom = 16)
                addView(summary, progressBar(todayTotal, target, R.color.white, R.color.hero_track))
                addView(summary, textView(getString(R.string.progress_percent, percentage(todayTotal, target)), 13f, color = getColor(R.color.hero_text)), top = 10)
                addCard(column, summary)

                val chartCard = cardColumn()
                addView(chartCard, textView(getString(R.string.weekly_chart_title), 17f, true), bottom = 4)
                addView(chartCard, textView(getString(R.string.weekly_chart_subtitle), 13f, color = mutedColor()), bottom = 8)
                addView(chartCard, weeklyChart(weekEntries, weekStart, target))
                addCard(column, chartCard)

                addView(column, textView(getString(R.string.add_water), 18f, true), bottom = 10)
                val quickAmounts = horizontalRow()
                listOf(250, 500, 750).forEachIndexed { index, amount ->
                    val button = secondaryButton(getString(R.string.amount_milliliters, amount)) { addWater(amount) }.apply {
                        minimumWidth = 0
                        minWidth = 0
                        setPadding(dp(4), 0, dp(4), 0)
                    }
                    quickAmounts.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (index > 0) marginStart = dp(8)
                    })
                }
                addView(column, quickAmounts, bottom = 8)
                addView(column, secondaryButton(getString(R.string.custom_amount)) { showCustomAmountDialog() }, bottom = 18)

                addView(column, textView(getString(R.string.today_history), 18f, true), bottom = 10)
                val historyCard = cardColumn()
                if (todayEntries.isEmpty()) {
                    addView(historyCard, centeredText(getString(R.string.no_water_yet), 14f, color = mutedColor()))
                } else {
                    todayEntries.take(5).forEachIndexed { index, entry ->
                        val row = horizontalRow()
                        val drop = ImageView(this).apply {
                            setImageResource(R.drawable.ic_water_drop)
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                                marginEnd = dp(10)
                                gravity = Gravity.CENTER_VERTICAL
                            }
                        }
                        addView(row, drop)
                        addView(row, textView(formatTime(entry.loggedAt), 15f), weight = 1f)
                        addView(
                            row,
                            textView(
                                getString(R.string.amount_milliliters, entry.amountMl),
                                15f,
                                true,
                                getColor(R.color.brand_blue)
                            )
                        )
                        addView(historyCard, row, bottom = if (index == minOf(todayEntries.size, 5) - 1) 0 else 12)
                    }
                }
                addCard(column, historyCard)
                showDashboardContent(scroll)
            }
        }
    }

    private fun weeklyChart(entries: List<HydrationEntry>, weekStart: Long, target: Int): BarChart {
        val calendar = Calendar.getInstance().apply { timeInMillis = weekStart }
        val dayStarts = (0..6).map { offset ->
            Calendar.getInstance().apply {
                timeInMillis = calendar.timeInMillis
                add(Calendar.DAY_OF_YEAR, offset)
            }.let { startOfDay(it.timeInMillis) }
        }
        val totals = entries.groupBy { startOfDay(it.loggedAt) }.mapValues { (_, dayEntries) ->
            dayEntries.sumOf { it.amountMl }
        }
        val chart = BarChart(this)
        val bars = dayStarts.mapIndexed { index, day -> BarEntry(index.toFloat(), (totals[day] ?: 0).toFloat()) }
        val dataSet = BarDataSet(bars, getString(R.string.chart_water)).apply {
            color = ContextCompat.getColor(this@MainActivity, R.color.brand_blue)
            isDrawValuesEnabled = false
        }
        chart.data = BarData(dataSet).apply { barWidth = 0.58f }
        chart.description.isEnabled = false
        chart.legend.isEnabled = false
        chart.isDrawGridBackgroundEnabled = false
        chart.isFitBarsEnabled = true
        chart.axisRight.isEnabled = false
        chart.axisLeft.axisMinimum = 0f
        chart.axisLeft.gridColor = getColor(R.color.chart_grid)
        chart.axisLeft.gridLineWidth = 0.8f
        val highestTotal = (totals.values.maxOrNull() ?: 0).toFloat()
        chart.axisLeft.axisMaximum = max(max(target.toFloat(), highestTotal) * 1.2f, 1000f)
        chart.axisLeft.labelCount = 4
        chart.axisLeft.isForceLabelsEnabled = false
        chart.axisLeft.textColor = mutedColor()
        chart.axisLeft.textSize = 10f
        chart.axisLeft.valueFormatter = IAxisValueFormatter { value, _ ->
            String.format(displayLocale(), "%.0fL", value / 1000f)
        }
        chart.xAxis.position = XAxis.XAxisPosition.BOTTOM
        chart.xAxis.granularity = 1f
        chart.xAxis.isDrawGridLinesEnabled = false
        chart.xAxis.textColor = mutedColor()
        chart.xAxis.textSize = 10f
        chart.xAxis.valueFormatter = IAxisValueFormatter { value, _ ->
            val dayIndex = value.toInt()
            dayStarts.getOrNull(dayIndex)?.let {
                Calendar.getInstance().apply { timeInMillis = it }.getDisplayName(
                    Calendar.DAY_OF_WEEK,
                    Calendar.SHORT,
                    displayLocale()
                ).orEmpty()
            }.orEmpty()
        }
        chart.isScaleEnabled = false
        chart.isDoubleTapToZoomEnabled = false
        chart.setExtraOffsets(8f, 8f, 8f, 8f)
        chart.animateY(500)
        return chart.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(210))
            contentDescription = getString(R.string.weekly_chart_title)
        }
    }

    private fun renderGoals() {
        showLoading()
        val todayStart = startOfDay(System.currentTimeMillis())
        val userId = profile?.id ?: return
        databaseExecutor.execute {
            val goals = dao.getGoals(userId)
            val todayTotal = dao.getEntriesBetween(userId, todayStart, endOfDay(todayStart)).sumOf { it.amountMl }
            val historyStart = goals.minOfOrNull { startOfDay(it.createdAt) } ?: todayStart
            val historyEntries = dao.getEntriesSince(userId, historyStart)
            runOnUiThread {
                if (selectedTab != R.id.nav_goals || settingsScreenVisible || profile == null) return@runOnUiThread
                val target = goals.firstOrNull()?.targetMl ?: DEFAULT_GOAL_ML
                val (scroll, column) = createScrollColumn()
                addView(column, textView(getString(R.string.goals_intro), 14f, color = mutedColor()), bottom = 16)

                val progressCard = cardColumn()
                addView(progressCard, textView(getString(R.string.current_goal), 14f, color = mutedColor()), bottom = 6)
                addView(progressCard, textView(getString(R.string.goal_liters, formatLiters(target)), 27f, true), bottom = 12)
                addView(progressCard, progressBar(todayTotal, target))
                addView(progressCard, textView(getString(R.string.progress_percent, percentage(todayTotal, target)), 13f, color = mutedColor()), top = 8)
                addCard(column, progressCard)

                addView(column, textView(getString(R.string.set_daily_goal), 18f, true), bottom = 10)
                val targetInput = addTextInput(column, getString(R.string.goal_input_hint), InputType.TYPE_CLASS_NUMBER)
                targetInput.setText(target.toString())
                targetInput.setSelection(targetInput.text?.length ?: 0)
                addView(column, primaryButton(getString(R.string.save_goal)) {
                    val newTarget = targetInput.text?.toString()?.toIntOrNull()
                    if (newTarget == null || newTarget !in MIN_GOAL_ML..MAX_GOAL_ML) {
                        targetInput.error = getString(R.string.invalid_goal)
                    } else {
                        databaseExecutor.execute {
                            val userId = profile?.id ?: return@execute
                            dao.insertGoal(GoalSnapshot(targetMl = newTarget, createdAt = System.currentTimeMillis(), userId = userId))
                            runOnUiThread {
                                Toast.makeText(this, R.string.goal_saved, Toast.LENGTH_SHORT).show()
                                if (!settingsScreenVisible) renderGoals()
                            }
                        }
                    }
                }, bottom = 20)

                addView(column, textView(getString(R.string.goal_history), 18f, true), bottom = 10)
                val historyCard = cardColumn()
                if (goals.isEmpty()) {
                    addView(historyCard, textView(getString(R.string.no_goal_history), 14f, color = mutedColor()))
                } else {
                    goals.take(12).forEachIndexed { index, goal ->
                        val dayStart = startOfDay(goal.createdAt)
                        val nextDay = endOfDay(dayStart)
                        val consumed = historyEntries.asSequence()
                            .filter { it.loggedAt in dayStart until nextDay }
                            .sumOf { it.amountMl }
                        val status = if (consumed >= goal.targetMl) R.string.goal_reached else R.string.goal_not_reached
                        val line = getString(
                            R.string.goal_history_entry,
                            formatDate(goal.createdAt),
                            formatLiters(goal.targetMl),
                            getString(status)
                        )
                        addView(historyCard, textView(line, 14f), bottom = if (index == minOf(goals.size, 12) - 1) 0 else 12)
                    }
                }
                addCard(column, historyCard)
                showContent(scroll)
            }
        }
    }

    private fun renderTips() {
        toolbarTitle.text = getString(R.string.tab_tips)

        val isNightMode = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

        val bgBg = if (isNightMode) Color.parseColor("#121212") else getColor(R.color.surface_tint)
        val cardBg = if (isNightMode) Color.parseColor("#1E1E1E") else getColor(R.color.white)
        val textPrimary = if (isNightMode) Color.WHITE else getColor(R.color.ink)
        val textMuted = if (isNightMode) Color.parseColor("#AAAAAA") else getColor(R.color.muted_ink)
        val userBubbleBg = if (isNightMode) Color.parseColor("#2A4365") else getColor(R.color.brand_blue)
        val iconColor = if (isNightMode) Color.WHITE else getColor(R.color.brand_blue)

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgBg)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val headerBar = horizontalRow().apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(bgBg)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        val backBtn = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_revert)
            setColorFilter(iconColor)
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(16) }
            contentDescription = "Back"
            setOnClickListener { bottomNavigation.selectedItemId = R.id.nav_dashboard }
        }
        headerBar.addView(backBtn)

        val titlesCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titlesCol.addView(textView(getString(R.string.gemini_advisor_title), 18f, bold = true, color = textPrimary))
        titlesCol.addView(textView(getString(R.string.gemini_advisor_desc), 12f, color = textMuted), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        headerBar.addView(titlesCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        rootLayout.addView(headerBar)

        val chatScroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val chatStream = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgBg)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        chatScroll.addView(chatStream)
        rootLayout.addView(chatScroll)

        fun createAssistantBubble(text: String, isLoading: Boolean = false): LinearLayout {
            val bubbleRow = horizontalRow().apply {
                gravity = Gravity.START or Gravity.TOP
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(12)
                }
            }
            val bubbleCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(cardBg)
                    cornerRadius = dp(16).toFloat()
                    if (!isNightMode) {
                        setStroke(dp(1), getColor(R.color.card_stroke))
                    }
                }
                setPadding(dp(16), dp(12), dp(16), dp(12))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val msgText = textView(text, 14f, color = if (isLoading) textMuted else textPrimary)
            bubbleCard.addView(msgText)
            bubbleRow.addView(bubbleCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return bubbleRow
        }

        fun createUserBubble(text: String): LinearLayout {
            val bubbleRow = horizontalRow().apply {
                gravity = Gravity.END or Gravity.TOP
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(12)
                }
            }
            val bubbleCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(userBubbleBg)
                    cornerRadius = dp(16).toFloat()
                }
                setPadding(dp(16), dp(12), dp(16), dp(12))
            }
            val msgText = textView(text, 14f, color = Color.WHITE)
            bubbleCard.addView(msgText)
            bubbleRow.addView(bubbleCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(48)
            })
            return bubbleRow
        }

        fun resetChat() {
            chatStream.removeAllViews()
            val defaultBubble = createAssistantBubble(getString(R.string.gemini_default_response))
            chatStream.addView(defaultBubble)
            chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_UP) }
        }

        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgBg)
            setPadding(dp(16), dp(8), dp(16), dp(16))
        }

        val inputContainer = horizontalRow().apply {
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(cardBg)
                cornerRadius = dp(28).toFloat()
                if (!isNightMode) {
                    setStroke(dp(1), getColor(R.color.card_stroke))
                }
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        val plusBtn = ImageView(this).apply {
            setImageResource(R.drawable.ic_add)
            setColorFilter(iconColor)
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(10) }
            contentDescription = "Attach photo"
            setOnClickListener {
                aiPhotoPicker.launch(arrayOf("image/*"))
            }
        }
        inputContainer.addView(plusBtn)

        val promptInput = android.widget.EditText(this).apply {
            hint = getString(R.string.gemini_input_hint)
            setHintTextColor(if (isNightMode) Color.parseColor("#777777") else getColor(R.color.muted_ink))
            setTextColor(textPrimary)
            textSize = 14f
            background = null
            maxLines = 4
            imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        inputContainer.addView(promptInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val sendBtn = ImageView(this).apply {
            setImageResource(R.drawable.ic_send)
            setColorFilter(iconColor)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                leftMargin = dp(8)
            }
            contentDescription = "Send"
        }
        inputContainer.addView(sendBtn)

        fun submitPrompt(queryText: String) {
            val userPrompt = queryText.trim()
            if (userPrompt.isNotBlank()) {
                promptInput.setText("")
                val userBubble = createUserBubble(userPrompt)
                chatStream.addView(userBubble)

                val loadingBubble = createAssistantBubble(getString(R.string.loading), isLoading = true)
                chatStream.addView(loadingBubble)

                chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }

                databaseExecutor.execute {
                    val response = generateAiResponse(userPrompt)
                    runOnUiThread {
                        val answerBubble = createAssistantBubble(response, isLoading = false)
                        val idx = chatStream.indexOfChild(loadingBubble)
                        if (idx >= 0) {
                            chatStream.removeViewAt(idx)
                            chatStream.addView(answerBubble, idx)
                        }
                        chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
                    }
                }
            }
        }

        activeAiSubmitPrompt = { query ->
            submitPrompt(query)
        }

        sendBtn.setOnClickListener {
            submitPrompt(promptInput.text?.toString().orEmpty())
        }

        promptInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitPrompt(promptInput.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }

        bottomPanel.addView(inputContainer)
        rootLayout.addView(bottomPanel)

        resetChat()
        showContent(rootLayout)
    }

    private fun createProfileAvatar(currentProfile: UserProfile): View {
        val avatar = MaterialCardView(this).apply {
            radius = dp(48).toFloat()
            cardElevation = dp(2).toFloat()
            strokeWidth = dp(2)
            strokeColor = getColor(R.color.brand_blue_light)
            setCardBackgroundColor(getColor(R.color.logo_badge))
            clipToOutline = true
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.change_profile_photo)
            setOnClickListener { profilePhotoPicker.launch(arrayOf("image/*")) }
        }
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            val savedUri = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                .getString(profilePhotoKey(currentProfile.id), null)
            if (savedUri == null) {
                setImageResource(R.drawable.ic_water_drop)
                setPadding(dp(18), dp(18), dp(18), dp(18))
            } else {
                setImageURI(savedUri.toUri())
            }
        }
        avatar.addView(image, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        return avatar.also {
            it.layoutParams = LinearLayout.LayoutParams(dp(96), dp(96)).apply { gravity = Gravity.CENTER }
        }
    }

    private fun renderProfile() {
        val currentProfile = profile ?: run {
            showAuth(signUp = false)
            return
        }
        val (scroll, column) = createScrollColumn()
        val accountCard = cardColumn()
        addView(accountCard, createProfileAvatar(currentProfile), bottom = 4)
        addView(accountCard, textButton(getString(R.string.change_profile_photo)) {
            profilePhotoPicker.launch(arrayOf("image/*"))
        }, bottom = 4)
        addView(accountCard, centeredText(currentProfile.name, 22f, true), bottom = 4)
        addView(accountCard, centeredText(currentProfile.email, 14f, color = mutedColor()), bottom = 8)
        addView(accountCard, centeredText(getString(
            R.string.birth_date_value,
            formatDate(currentProfile.birthDateMillis)
        ), 14f))
        addCard(column, accountCard)
        addView(column, secondaryButton(getString(R.string.switch_account)) {
            openSavedAccounts()
        }, bottom = 8)
        addView(column, secondaryButton(getString(R.string.sign_out)) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.sign_out)
                .setMessage(R.string.sign_out_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.sign_out) { _, _ ->
                    getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit {
                        putBoolean(KEY_SESSION_ACTIVE, false)
                    }
                    profile = null
                    showAuth(signUp = false)
                }
                .show()
        })
        showContent(scroll)
    }

    private fun openSavedAccounts() {
        databaseExecutor.execute {
            val accounts = dao.getProfiles()
            runOnUiThread {
                if (accounts.isEmpty()) {
                    Toast.makeText(this, R.string.no_saved_accounts, Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.switch_account)
                    .setItems(accounts.map { "${it.name} · ${it.email}" }.toTypedArray()) { _, index ->
                        profile = accounts[index]
                        openMainApp()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        }
    }

    private fun renderSettings() {
        val currentProfile = profile ?: return
        settingsScreenVisible = true
        toolbarTitle.text = getString(R.string.settings)
        showLoading()
        val userId = currentProfile.id
        databaseExecutor.execute {
            val target = dao.getLatestGoal(userId)?.targetMl ?: DEFAULT_GOAL_ML
            runOnUiThread {
                if (!settingsScreenVisible || profile?.id != userId) return@runOnUiThread
                val (scroll, column) = createScrollColumn()
                val preferences = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                addView(column, textButton(getString(R.string.back_to_profile)) {
                    settingsScreenVisible = false
                    openTab(selectedTab)
                }, bottom = 12)

                addView(column, textView(getString(R.string.appearance), 18f, true), bottom = 8)
                val theme = preferences.getString(KEY_THEME, THEME_SYSTEM) ?: THEME_SYSTEM
                val themeLabel = when (theme) {
                    THEME_LIGHT -> getString(R.string.theme_light)
                    THEME_DARK -> getString(R.string.theme_dark)
                    else -> getString(R.string.theme_system)
                }
                addView(column, secondaryButton(getString(R.string.theme_setting, themeLabel)) {
                    val modes = arrayOf(getString(R.string.theme_light), getString(R.string.theme_dark), getString(R.string.theme_system))
                    MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.appearance)
                        .setItems(modes) { _, index ->
                            val selectedTheme = arrayOf(THEME_LIGHT, THEME_DARK, THEME_SYSTEM)[index]
                            preferences.edit { putString(KEY_THEME, selectedTheme) }
                            applySavedTheme()
                        }
                        .show()
                }, bottom = 18)

                addView(column, textView(getString(R.string.language), 18f, true), bottom = 8)
                val languageLabel = languageName(selectedLanguage())
                addView(column, secondaryButton(getString(R.string.language_setting, languageLabel)) {
                    val codes = arrayOf("fr", "en", "ar")
                    val labels = arrayOf(getString(R.string.language_french), getString(R.string.language_english), getString(R.string.language_arabic))
                    MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.language)
                        .setItems(labels) { _, index ->
                            preferences.edit { putString(KEY_LANGUAGE, codes[index]) }
                            applyAppLocale()
                        }
                        .show()
                }, bottom = 18)

                addView(column, textView(getString(R.string.country), 18f, true), bottom = 8)
                val countryCodes = arrayOf("FR", "US", "EG")
                val countryNames = resources.getStringArray(R.array.country_names)
                val countryName = countryNames[countryCodes.indexOf(selectedCountry()).coerceAtLeast(0)]
                addView(column, secondaryButton(getString(R.string.country_setting, countryName)) {
                    MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.country)
                        .setItems(countryNames) { _, index ->
                            preferences.edit { putString(KEY_COUNTRY, countryCodes[index]) }
                            applyAppLocale()
                        }
                        .show()
                }, bottom = 18)

                addView(column, textView(getString(R.string.reminders), 18f, true), bottom = 4)
                addView(column, textView(getString(R.string.reminders_description), 14f, color = mutedColor()), bottom = 8)
                val reminderRow = horizontalRow().apply { gravity = Gravity.CENTER_VERTICAL }
                addView(reminderRow, textView(getString(R.string.reminders), 15f, true), weight = 1f)
                val reminderSwitch = SwitchCompat(this).apply {
                    isChecked = currentProfile.remindersEnabled
                    contentDescription = getString(R.string.reminders)
                }
                reminderSwitch.setOnCheckedChangeListener { _, enabled ->
                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        updateReminderPreference(enabled)
                    }
                }
                addView(reminderRow, reminderSwitch)
                addView(column, reminderRow, bottom = 18)

                addView(column, textView(getString(R.string.current_goal), 18f, true), bottom = 4)
                addView(column, textView(getString(R.string.goal_liters, formatLiters(target)), 16f, color = mutedColor()), bottom = 8)
                addView(column, secondaryButton(getString(R.string.settings_goal_action)) {
                    if (bottomNavigation.selectedItemId == R.id.nav_goals) {
                        settingsScreenVisible = false
                        openTab(R.id.nav_goals)
                    } else {
                        bottomNavigation.selectedItemId = R.id.nav_goals
                    }
                }, bottom = 18)
                addView(column, textView(getString(R.string.local_data_note), 13f, color = mutedColor()), bottom = 12)
                showContent(scroll)
            }
        }
    }

    private fun languageName(languageCode: String): String = when (languageCode) {
        "en" -> getString(R.string.language_english)
        "ar" -> getString(R.string.language_arabic)
        else -> getString(R.string.language_french)
    }

    private fun selectedLanguage(): String {
        val language = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
            .getString(KEY_LANGUAGE, Locale.getDefault().language) ?: "fr"
        return language.takeIf { it in setOf("fr", "en", "ar") } ?: "fr"
    }

    private fun selectedCountry(): String {
        val country = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
            .getString(KEY_COUNTRY, Locale.getDefault().country.ifBlank { "FR" }) ?: "FR"
        return country.takeIf { it in setOf("FR", "US", "EG") } ?: "FR"
    }

    private fun displayLocale(): Locale = Locale.Builder()
        .setLanguage(selectedLanguage())
        .setRegion(selectedCountry())
        .build()

    private fun applyAppLocale() {
        val country = selectedCountry()
        AppCompatDelegate.setApplicationLocales(
            LocaleListCompat.forLanguageTags("${selectedLanguage()}-$country")
        )
    }

    private fun applySavedTheme() {
        val theme = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
            .getString(KEY_THEME, THEME_SYSTEM)
        AppCompatDelegate.setDefaultNightMode(when (theme) {
            THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        })
    }

    private fun styleToolbar() {
        toolbar.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(getColor(R.color.brand_blue_dark), getColor(R.color.brand_blue))
        ).apply {
            cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, dp(22).toFloat(), dp(22).toFloat(), dp(22).toFloat(), dp(22).toFloat())
        }
        toolbar.elevation = dp(4).toFloat()
        toolbarTitle.setTextColor(Color.WHITE)
        findViewById<ImageView>(R.id.toolbar_icon).setColorFilter(Color.WHITE)
        settingsButton.setColorFilter(Color.WHITE)
    }

    private fun updateReminderPreference(enabled: Boolean) {
        databaseExecutor.execute {
            val userId = profile?.id ?: return@execute
            dao.setRemindersEnabled(userId, enabled)
            runOnUiThread {
                profile = profile?.copy(remindersEnabled = enabled)
                ReminderWorker.setEnabled(this, enabled)
                if (settingsScreenVisible) renderSettings()
                Toast.makeText(this, if (enabled) R.string.reminders_enabled else R.string.reminders_disabled, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun addWater(amountMl: Int) {
        if (amountMl !in MIN_ENTRY_ML..MAX_ENTRY_ML) {
            Toast.makeText(this, R.string.invalid_amount, Toast.LENGTH_SHORT).show()
            return
        }
        databaseExecutor.execute {
            val userId = profile?.id ?: return@execute
            dao.insertEntry(HydrationEntry(amountMl = amountMl, loggedAt = System.currentTimeMillis(), userId = userId))
            runOnUiThread {
                Toast.makeText(this, R.string.water_saved, Toast.LENGTH_SHORT).show()
                if (selectedTab == R.id.nav_dashboard && !settingsScreenVisible) renderDashboard()
            }
        }
    }

    private fun showCustomAmountDialog() {
        val amountInput = TextInputEditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = getString(R.string.amount_hint_ml)
        }
        val inputLayout = TextInputLayout(this).apply {
            hint = getString(R.string.amount_hint_ml)
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            addView(amountInput)
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.custom_amount)
            .setView(inputLayout)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val amount = amountInput.text?.toString()?.toIntOrNull()
                if (amount == null || amount !in MIN_ENTRY_ML..MAX_ENTRY_ML) {
                    Toast.makeText(this, R.string.invalid_amount, Toast.LENGTH_SHORT).show()
                } else {
                    addWater(amount)
                }
            }
            .show()
    }

    private fun shareTip(tip: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, tip)
        }
        startActivity(Intent.createChooser(shareIntent, getString(R.string.share_tip)))
    }

    private fun showDashboardContent(scroll: ScrollView) {
        scroll.setPadding(scroll.paddingLeft, scroll.paddingTop, scroll.paddingRight, dp(96))
        scroll.clipToPadding = false
        val frame = android.widget.FrameLayout(this)
        frame.addView(scroll, android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val addButton = FloatingActionButton(this).apply {
            setImageResource(R.drawable.ic_add)
            contentDescription = getString(R.string.add_water)
            setOnClickListener { showCustomAmountDialog() }
        }
        frame.addView(addButton, android.widget.FrameLayout.LayoutParams(dp(56), dp(56), Gravity.END or Gravity.BOTTOM).apply {
            marginEnd = dp(16)
            bottomMargin = dp(16)
        })
        showContent(frame)
    }

    private fun showLoading() {
        val frame = android.widget.FrameLayout(this)
        val loading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val pulse = createLogo(48)
        loading.addView(pulse)
        loading.addView(ProgressBar(this).apply { isIndeterminate = true }, LinearLayout.LayoutParams(dp(36), dp(36)).apply {
            topMargin = dp(16)
        })
        loading.addView(centeredText(getString(R.string.loading), 14f, color = mutedColor()), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
        frame.addView(loading, android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
        showContent(frame)
        loadingAnimator = ObjectAnimator.ofFloat(pulse, View.ROTATION, 0f, 360f).apply {
            duration = 1800
            repeatCount = ObjectAnimator.INFINITE
            start()
        }
    }

    private fun showContent(view: View) {
        loadingAnimator?.cancel()
        loadingAnimator = null
        contentContainer.removeAllViews()
        val direction = transitionOffset
        transitionOffset = 0f
        view.alpha = 0f
        view.translationX = direction * dp(28).toFloat()
        view.translationY = if (direction == 0f) dp(10).toFloat() else 0f
        contentContainer.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        view.animate().alpha(1f).translationX(0f).translationY(0f).setDuration(280).start()
    }

    private fun setScreenChrome(showToolbar: Boolean, showNavigation: Boolean) {
        toolbar.visibility = if (showToolbar) View.VISIBLE else View.GONE
        bottomNavigation.visibility = if (showNavigation) View.VISIBLE else View.GONE
        latestInsets?.let { applyWindowInsets(it) }
    }

    private fun applyWindowInsets(insets: WindowInsetsCompat) {
        latestInsets = insets
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
        val root = findViewById<View>(R.id.main)
        root.setPadding(bars.left, bars.top, bars.right, 0)
        bottomNavigation.setPadding(0, 0, 0, bars.bottom)
        val navigationHeight = if (bottomNavigation.visibility == View.VISIBLE) {
            bottomNavigation.height.takeIf { it > 0 } ?: (dp(80) + bars.bottom)
        } else {
            0
        }
        val contentBottom = if (bottomNavigation.visibility == View.VISIBLE) {
            (ime.bottom - navigationHeight).coerceAtLeast(0)
        } else {
            max(bars.bottom, ime.bottom)
        }
        contentContainer.setPadding(0, 0, 0, contentBottom)
    }

    private fun createScrollColumn(): Pair<ScrollView, LinearLayout> {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(20))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(column, android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        return scroll to column
    }

    private fun createLogo(sizeDp: Int = 88): View {
        val badge = MaterialCardView(this).apply {
            radius = dp(sizeDp).toFloat()
            cardElevation = 0f
            strokeWidth = 0
            preventCornerOverlap = false
            setCardBackgroundColor(getColor(R.color.logo_badge))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_water_drop)
            contentDescription = getString(R.string.app_name)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val iconSize = dp((sizeDp * 0.62f).toInt())
        badge.addView(logo, android.widget.FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
        return badge.also {
            it.layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply {
                gravity = Gravity.CENTER
            }
        }
    }

    private fun onboardingDots(selected: Int, count: Int): LinearLayout {
        val row = horizontalRow().apply { gravity = Gravity.CENTER }
        repeat(count) { index ->
            val selectedDot = index == selected
            val dot = View(this).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(99).toFloat()
                    setColor(getColor(if (selectedDot) R.color.brand_blue else R.color.dot_inactive))
                }
            }
            row.addView(dot, LinearLayout.LayoutParams(dp(if (selectedDot) 22 else 8), dp(8)).apply {
                if (index > 0) marginStart = dp(6)
            })
        }
        return row
    }

    private fun cardColumn(
        backgroundColor: Int = R.color.white,
        borderColor: Int = R.color.card_stroke
    ): LinearLayout {
        val card = MaterialCardView(this).apply {
            radius = dp(24).toFloat()
            cardElevation = dp(1).toFloat()
            setCardBackgroundColor(getColor(backgroundColor))
            strokeColor = getColor(borderColor)
            strokeWidth = dp(1)
            useCompatPadding = false
        }
        val inside = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        card.addView(inside, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        card.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        return inside.also { it.tag = card }
    }

    private fun addCard(parent: LinearLayout, cardContent: LinearLayout) {
        val card = cardContent.tag as MaterialCardView
        parent.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(16)
        })
    }

    private fun textView(
        text: CharSequence,
        size: Float = 15f,
        bold: Boolean = false,
        color: Int = getColor(R.color.ink)
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        includeFontPadding = true
    }

    private fun centeredText(
        text: CharSequence,
        size: Float = 15f,
        bold: Boolean = false,
        color: Int = getColor(R.color.ink)
    ): TextView = textView(text, size, bold, color).apply {
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
    }

    private fun primaryButton(text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(this).apply {
            this.text = text
            isAllCaps = false
            cornerRadius = dp(16)
            minHeight = dp(52)
            insetTop = 0
            insetBottom = 0
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

    private fun secondaryButton(text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            this.text = text
            isAllCaps = false
            cornerRadius = dp(16)
            minHeight = dp(52)
            insetTop = 0
            insetBottom = 0
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

    private fun textButton(text: String, onClick: () -> Unit): TextView = textView(text, 14f, true, getColor(R.color.brand_blue)).apply {
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        minHeight = dp(44)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun addTextInput(parent: LinearLayout, hint: String, inputType: Int): TextInputEditText {
        val editText = TextInputEditText(this).apply {
            this.inputType = inputType
            isSingleLine = true
            textSize = 16f
            setTextColor(getColor(R.color.ink))
        }
        val inputLayout = TextInputLayout(this).apply {
            this.hint = hint
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            boxStrokeWidth = dp(1)
            boxStrokeWidthFocused = dp(2)
            setBoxCornerRadii(dp(14).toFloat(), dp(14).toFloat(), dp(14).toFloat(), dp(14).toFloat())
            if (inputType and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_PASSWORD) {
                endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
            }
            addView(editText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val errorRow = horizontalRow().apply {
            visibility = View.GONE
            gravity = Gravity.CENTER_VERTICAL
        }
        val errorMark = textView("!", 13f, true, getColor(R.color.error_red)).apply {
            gravity = Gravity.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(6) }
        }
        val errorLabel = textView("", 12f, color = getColor(R.color.error_red))
        addView(errorRow, errorMark)
        addView(errorRow, errorLabel)
        wrapper.addView(inputLayout)
        wrapper.addView(errorRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4)
        })
        editText.tag = errorLabel
        editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                clearFieldError(editText)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        parent.addView(wrapper, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12)
        })
        return editText
    }

    private fun setFieldError(input: TextInputEditText, message: String) {
        val errorLabel = input.tag as? TextView ?: return
        errorLabel.text = message
        (errorLabel.parent as? View)?.visibility = View.VISIBLE
    }

    private fun clearFieldError(input: TextInputEditText) {
        val errorLabel = input.tag as? TextView ?: return
        errorLabel.text = ""
        (errorLabel.parent as? View)?.visibility = View.GONE
    }


    private fun horizontalRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun addView(
        parent: LinearLayout,
        child: View,
        top: Int = 0,
        bottom: Int = 0,
        weight: Float = 0f
    ) {
        val horizontal = parent.orientation == LinearLayout.HORIZONTAL
        val existing = child.layoutParams as? LinearLayout.LayoutParams
        val childWidth = when {
            weight > 0f && horizontal -> 0
            existing != null && existing.width > 0 -> existing.width
            horizontal -> ViewGroup.LayoutParams.WRAP_CONTENT
            else -> ViewGroup.LayoutParams.MATCH_PARENT
        }
        val childHeight = when {
            weight > 0f && !horizontal -> 0
            existing != null && existing.height > 0 -> existing.height
            else -> ViewGroup.LayoutParams.WRAP_CONTENT
        }
        parent.addView(child, LinearLayout.LayoutParams(childWidth, childHeight, weight).apply {
            topMargin = if (top != 0) dp(top) else existing?.topMargin ?: 0
            bottomMargin = if (bottom != 0) dp(bottom) else existing?.bottomMargin ?: 0
            marginStart = existing?.marginStart ?: 0
            marginEnd = existing?.marginEnd ?: 0
            gravity = existing?.gravity ?: Gravity.NO_GRAVITY
        })
    }

    private fun progressBar(
        consumed: Int,
        goal: Int,
        progressColor: Int = R.color.brand_blue,
        trackColor: Int = R.color.card_stroke
    ): ProgressBar = ProgressBar(
        this,
        null,
        android.R.attr.progressBarStyleHorizontal
    ).apply {
        max = 100
        progress = percentage(consumed, goal)
        progressTintList = android.content.res.ColorStateList.valueOf(getColor(progressColor))
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(getColor(trackColor))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8))
    }

    private fun percentage(consumed: Int, goal: Int): Int =
        ((consumed.toFloat() / goal.coerceAtLeast(1)) * 100).toInt().coerceIn(0, 100)

    private fun formatLiters(amountMl: Int): String =
        String.format(displayLocale(), "%.1f", amountMl / 1000f)

    private fun formatDate(timeMillis: Long): String =
        java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, displayLocale()).format(timeMillis)

    private fun formatDate(date: LocalDate): String =
        java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, displayLocale())
            .format(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())

    private fun formatTime(timeMillis: Long): String =
        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, displayLocale()).format(timeMillis)

    private fun startOfDay(timeMillis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = timeMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun endOfDay(startMillis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = startMillis
        add(Calendar.DAY_OF_YEAR, 1)
    }.timeInMillis

    private fun mutedColor(): Int = getColor(R.color.muted_ink)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun generateAiResponse(query: String): String {
        val lower = query.lowercase(Locale.ROOT).trim()
        val lang = selectedLanguage()
        return when {
            "photo" in lower || "image" in lower || "upload" in lower -> {
                when (lang) {
                    "ar" -> "تم استلام الصورة بنجاح! يبدو أنك تبقي زجاجة/كوب الماء بالقرب منك. هذه عادة ممتازة للحفاظ على الترطيب. استمر في الشرب بانتظام!"
                    "en" -> "Hydration photo received! Keeping a water bottle or glass visible near you is a great habit to stay hydrated throughout the day. Keep up the good routine!"
                    else -> "Photo d'hydratation reçue ! Garder une bouteille d'eau à portée de vue est une excellente habitude pour maintenir une bonne hydratation au quotidien. Continuez ainsi !"
                }
            }
            "sport" in lower || "exercice" in lower || "workout" in lower || "gym" in lower || "muscu" in lower || "course" in lower || "running" in lower || "رياضة" in lower || "تمرين" in lower -> {
                when (lang) {
                    "ar" -> "نصيحة الترطيب الرياضي:\n• قبل التمرين: اشرب حوالي 500 مل قبل 30 دقيقة.\n• خلال التمرين: خذ رشفات صغيرة (150-200 مل) كل 15-20 دقيقة.\n• بعد التمرين: عوّض السوائل المفقودة بالماء والمعادن لتسريع الاستشفاء."
                    "en" -> "Workout Hydration Guide:\n• Before: Drink ~500 ml about 30-45 minutes before training.\n• During: Take small sips (150-200 ml) every 15-20 minutes.\n• After: Replenish fluid losses with water and electrolytes to recover faster."
                    else -> "Guide d'hydratation sportive :\n• Avant l'effort : Buvez 500 ml environ 30 à 45 minutes avant votre séance.\n• Pendant : Prenez de petites gorgées (150 à 200 ml) toutes les 15 à 20 minutes.\n• Après : Buvez 500 ml d'eau fraîche pour bien récupérer."
                }
            }
            "chaud" in lower || "soleil" in lower || "ete" in lower || "été" in lower || "canicule" in lower || "hot" in lower || "summer" in lower || "حر" in lower || "شمس" in lower || "صيف" in lower -> {
                when (lang) {
                    "ar" -> "الترطيب في الطقس الحار:\n• زِد استهلاكك اليومي بـ 500 إلى 1000 مل إضافية.\n• لا تنتظر حتى تشعر بالعطش الشديد؛ اشرب كميات صغيرة بانتظام.\n• تناول الفواكه المرطبة مثل البطيخ والخيار."
                    "en" -> "Hot Weather Hydration:\n• Add 500 to 1,000 ml to your daily baseline.\n• Don't wait until you feel thirsty; drink small amounts regularly.\n• Enjoy water-rich fruits like watermelon and cucumbers."
                    else -> "Hydratation par forte chaleur :\n• Augmentez votre consommation habituelle de 500 ml à 1 litre.\n• Buvez régulièrement par petites quantités sans attendre d'avoir soif.\n• Consommez des fruits riches en eau (pastèque, concombre, melon)."
                }
            }
            "travail" in lower || "bureau" in lower || "work" in lower || "desk" in lower || "ecran" in lower || "écran" in lower || "عمل" in lower || "مكتب" in lower || "تركيز" in lower -> {
                when (lang) {
                    "ar" -> "الترطيب أثناء العمل المكتبي:\n• ضع زجاجة ماء بجوار شاشتك لتتذكر الشرب باستمرار.\n• اشرب كوبًا عند بداية كل ساعة أو استراحة.\n• يقلل شرب الماء المنتظم من التعب والصداع ويزيد من التركيز الذهني بنسبة 15%."
                    "en" -> "Desk & Focus Hydration:\n• Keep a refillable bottle right beside your monitor.\n• Take a sip at the start of every hour or after each task.\n• Proper hydration reduces cognitive fatigue, prevents headaches, and boosts focus by up to 15%."
                    else -> "Hydratation au bureau & concentration :\n• Gardez une gourde bien en vue sur votre bureau.\n• Buvez un verre d'eau au début de chaque heure ou lors de vos pauses d'écran.\n• Une bonne hydratation réduit les maux de tête et booste votre concentration jusqu'à 15%."
                }
            }
            else -> {
                when (lang) {
                    "ar" -> "إجابة Gemini للترطيب:\nالحفاظ على ترطيب الجسم بانتظام هو المفتاح لتحسين الطاقة والصحة العامة. ابدأ صباحك بكوب ماء، واجعل الماء رفيقك طوال اليوم. يمكنك سؤالي عن التمارين، الطقس الحار، أو هدفك اليومي!"
                    "en" -> "Gemini Hydration Response:\nConsistent hydration throughout the day is essential for steady energy, healthy metabolism, and mental clarity. Drink a glass upon waking and keep sipping regularly. Feel free to ask about workout hydration or daily targets!"
                    else -> "Réponse de Gemini Hydratation :\nUne hydratation régulière et continue tout au long de la journée est la clé pour maintenir un bon niveau d'énergie, une belle peau et une digestion optimale. Commencez dès le réveil par un grand verre d'eau."
                }
            }
        }
    }

    companion object {
        private const val PREFERENCES_NAME = "aquapulse_preferences"
        private const val KEY_ONBOARDING_COMPLETE = "onboarding_complete"
        private const val KEY_SESSION_ACTIVE = "session_active"
        private const val KEY_PROFILE_ID = "profile_id"
        private const val KEY_RESTORED_TAB = "restored_tab"
        private const val KEY_RESTORED_SETTINGS = "restored_settings"
        private const val KEY_THEME = "theme"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_COUNTRY = "country"
        private const val THEME_LIGHT = "light"
        private const val THEME_DARK = "dark"
        private const val THEME_SYSTEM = "system"
        private fun profilePhotoKey(profileId: Int): String = "profile_photo_$profileId"
        private const val DEFAULT_GOAL_ML = 2_000
        private const val MIN_GOAL_ML = 250
        private const val MAX_GOAL_ML = 10_000
        private const val MIN_ENTRY_ML = 1
        private const val MAX_ENTRY_ML = 3_000
    }
}
