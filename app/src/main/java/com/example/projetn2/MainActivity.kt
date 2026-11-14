package com.example.projetn2

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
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
    private lateinit var toolbarTitle: TextView
    private lateinit var bottomNavigation: BottomNavigationView
    private var profile: UserProfile? = null
    private var selectedTab = R.id.nav_dashboard
    private var onboardingPage = 0
    private var signupMode = true
    private var selectedBirthDate: LocalDate? = null

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            updateReminderPreference(true)
        } else {
            Toast.makeText(this, R.string.notification_permission_needed, Toast.LENGTH_LONG).show()
            renderProfile()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        setContentView(R.layout.activity_main)

        val root = findViewById<View>(R.id.main)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        contentContainer = findViewById(R.id.content_container)
        toolbarTitle = findViewById(R.id.toolbar_title)
        bottomNavigation = findViewById(R.id.bottom_navigation)
        dao = HydrationDatabase.getInstance(this).hydrationDao()

        bottomNavigation.setOnItemSelectedListener { item ->
            openTab(item.itemId)
            true
        }

        databaseExecutor.execute {
            val savedProfile = dao.getProfile()
            runOnUiThread {
                profile = savedProfile
                val preferences = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                when {
                    !preferences.getBoolean(KEY_ONBOARDING_COMPLETE, false) -> showOnboardingPage()
                    savedProfile != null && preferences.getBoolean(KEY_SESSION_ACTIVE, false) -> openMainApp()
                    else -> showAuth(signUp = savedProfile == null)
                }
            }
        }
    }

    override fun onDestroy() {
        databaseExecutor.shutdown()
        super.onDestroy()
    }

    private fun showOnboardingPage() {
        toolbarTitle.visibility = View.VISIBLE
        toolbarTitle.text = getString(R.string.app_name)
        bottomNavigation.visibility = View.GONE

        val titles = resources.getStringArray(R.array.onboarding_titles)
        val descriptions = resources.getStringArray(R.array.onboarding_descriptions)
        val page = onboardingPage.coerceIn(titles.indices)
        val (scroll, column) = createScrollColumn()
        column.gravity = Gravity.CENTER_VERTICAL
        addView(column, createLogo())
        addView(column, textView(titles[page], 27f, bold = true), bottom = 10)
        addView(column, textView(descriptions[page], 16f, color = mutedColor()))
        addView(column, space(24))
        addView(column, textView(getString(R.string.onboarding_page, page + 1, titles.size), 13f, color = mutedColor()))
        addView(column, space(22))
        addView(column, primaryButton(if (page == titles.lastIndex) getString(R.string.get_started) else getString(R.string.next)) {
            if (page == titles.lastIndex) {
                getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit {
                    putBoolean(KEY_ONBOARDING_COMPLETE, true)
                }
                showAuth(signUp = profile == null)
            } else {
                onboardingPage = page + 1
                showOnboardingPage()
            }
        })
        addView(column, textButton(getString(R.string.skip)) {
            getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit {
                putBoolean(KEY_ONBOARDING_COMPLETE, true)
            }
            showAuth(signUp = profile == null)
        }, top = 8)
        showContent(scroll)
    }

    private fun showAuth(signUp: Boolean) {
        signupMode = signUp
        selectedBirthDate = null
        toolbarTitle.visibility = View.VISIBLE
        toolbarTitle.text = getString(R.string.app_name)
        bottomNavigation.visibility = View.GONE

        val (scroll, column) = createScrollColumn()
        column.gravity = Gravity.CENTER_VERTICAL
        addView(column, createLogo())
        addView(column, textView(getString(if (signupMode) R.string.create_account else R.string.welcome_back), 26f, true), bottom = 6)
        addView(column, textView(getString(R.string.local_account_note), 14f, color = mutedColor()), bottom = 18)

        val nameInput = if (signupMode) addTextInput(column, getString(R.string.name), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS) else null
        val emailInput = addTextInput(column, getString(R.string.email), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val birthDateButton = if (signupMode) {
            secondaryButton(getString(R.string.choose_birth_date)) {}.also { button ->
                button.setOnClickListener {
                    showBirthDatePicker { date ->
                        selectedBirthDate = date
                        button.text = getString(R.string.birth_date_value, formatDate(date))
                    }
                }
                addView(column, button, bottom = 12)
            }
        } else {
            null
        }
        val passwordInput = addTextInput(column, getString(R.string.password), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)

        addView(column, primaryButton(getString(if (signupMode) R.string.create_account else R.string.sign_in)) {
            submitAuthentication(nameInput, emailInput, passwordInput)
        }, top = 4)
        addView(column, textButton(getString(if (signupMode) R.string.have_account else R.string.need_account)) {
            showAuth(signUp = !signupMode)
        }, top = 8)
        if (birthDateButton != null) {
            birthDateButton.contentDescription = getString(R.string.choose_birth_date)
        }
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
        val email = emailInput.text?.toString()?.trim().orEmpty()
        val password = passwordInput.text?.toString().orEmpty()
        if (signupMode && name.isBlank()) {
            nameInput?.error = getString(R.string.name_required)
            return
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailInput.error = getString(R.string.invalid_email)
            return
        }
        if (password.length < 8) {
            passwordInput.error = getString(R.string.password_too_short)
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
                val newProfile = UserProfile(
                    name = name,
                    email = email,
                    birthDateMillis = birthMillis,
                    passwordSalt = salt,
                    passwordHash = AccountSecurity.hashPassword(password, salt)
                )
                dao.saveProfile(newProfile)
                if (dao.getLatestGoal() == null) {
                    dao.insertGoal(GoalSnapshot(targetMl = DEFAULT_GOAL_ML, createdAt = System.currentTimeMillis()))
                }
                runOnUiThread {
                    profile = newProfile
                    openMainApp()
                }
            }
        } else {
            databaseExecutor.execute {
                val savedProfile = dao.getProfile()
                val validProfile = savedProfile?.takeIf {
                    it.email.equals(email, ignoreCase = true) &&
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
        getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit {
            putBoolean(KEY_SESSION_ACTIVE, true)
        }
        bottomNavigation.visibility = View.VISIBLE
        val alreadyOnDashboard = bottomNavigation.selectedItemId == R.id.nav_dashboard
        bottomNavigation.selectedItemId = R.id.nav_dashboard
        if (alreadyOnDashboard) openTab(R.id.nav_dashboard)
    }

    private fun openTab(tabId: Int) {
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
        databaseExecutor.execute {
            val todayEntries = dao.getEntriesBetween(todayStart, endOfDay(todayStart))
            val weekEntries = dao.getEntriesSince(weekStart)
            val target = dao.getLatestGoal()?.targetMl ?: DEFAULT_GOAL_ML
            runOnUiThread {
                if (selectedTab != R.id.nav_dashboard || profile == null) return@runOnUiThread
                val todayTotal = todayEntries.sumOf { it.amountMl }
                val (scroll, column) = createScrollColumn()
                val currentProfile = profile ?: return@runOnUiThread
                addView(column, textView(getString(R.string.dashboard_greeting, currentProfile.name), 17f, true), bottom = 4)
                addView(column, textView(getString(R.string.today_label, formatDate(System.currentTimeMillis())), 13f, color = mutedColor()), bottom = 16)

                val summary = cardColumn()
                addView(summary, textView(getString(R.string.consumed_today), 14f, color = mutedColor()), bottom = 6)
                addView(summary, textView(getString(R.string.amount_liters, formatLiters(todayTotal)), 31f, true), bottom = 8)
                addView(summary, textView(getString(R.string.daily_goal_value, formatLiters(target)), 14f, color = mutedColor()), bottom = 12)
                addView(summary, progressBar(todayTotal, target))
                addView(summary, textView(getString(R.string.progress_percent, percentage(todayTotal, target)), 13f, color = mutedColor()), top = 8)
                addCard(column, summary)

                val chartCard = cardColumn()
                addView(chartCard, textView(getString(R.string.weekly_chart_title), 17f, true), bottom = 4)
                addView(chartCard, textView(getString(R.string.weekly_chart_subtitle), 13f, color = mutedColor()), bottom = 8)
                addView(chartCard, weeklyChart(weekEntries, weekStart, target))
                addCard(column, chartCard)

                addView(column, textView(getString(R.string.add_water), 18f, true), bottom = 10)
                val quickAmounts = horizontalRow()
                listOf(250, 500, 750).forEach { amount ->
                    val button = primaryButton(getString(R.string.amount_milliliters, amount)) { addWater(amount) }
                    quickAmounts.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                        marginEnd = dp(6)
                    })
                }
                addView(column, quickAmounts, bottom = 8)
                addView(column, secondaryButton(getString(R.string.custom_amount)) { showCustomAmountDialog() }, bottom = 18)

                addView(column, textView(getString(R.string.today_history), 18f, true), bottom = 10)
                val historyCard = cardColumn()
                if (todayEntries.isEmpty()) {
                    addView(historyCard, textView(getString(R.string.no_water_yet), 14f, color = mutedColor()))
                } else {
                    todayEntries.take(5).forEachIndexed { index, entry ->
                        addView(historyCard, textView(
                            getString(R.string.water_entry, formatTime(entry.loggedAt), entry.amountMl),
                            15f
                        ), bottom = if (index == minOf(todayEntries.size, 5) - 1) 0 else 10)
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
        val highestTotal = (totals.values.maxOrNull() ?: 0).toFloat()
        chart.axisLeft.axisMaximum = max(max(target.toFloat(), highestTotal) * 1.2f, 1000f)
        chart.axisLeft.labelCount = 4
        chart.axisLeft.isForceLabelsEnabled = false
        chart.axisLeft.textColor = mutedColor()
        chart.axisLeft.textSize = 10f
        chart.axisLeft.valueFormatter = IAxisValueFormatter { value, _ ->
            String.format(Locale.getDefault(), "%.0fL", value / 1000f)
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
                    Locale.getDefault()
                ).orEmpty()
            }.orEmpty()
        }
        chart.setExtraOffsets(4f, 4f, 4f, 2f)
        chart.animateY(350)
        return chart.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(210))
            contentDescription = getString(R.string.weekly_chart_title)
        }
    }

    private fun renderGoals() {
        showLoading()
        val todayStart = startOfDay(System.currentTimeMillis())
        databaseExecutor.execute {
            val goals = dao.getGoals()
            val todayTotal = dao.getEntriesBetween(todayStart, endOfDay(todayStart)).sumOf { it.amountMl }
            val historyStart = goals.minOfOrNull { startOfDay(it.createdAt) } ?: todayStart
            val historyEntries = dao.getEntriesSince(historyStart)
            runOnUiThread {
                if (selectedTab != R.id.nav_goals || profile == null) return@runOnUiThread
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
                            dao.insertGoal(GoalSnapshot(targetMl = newTarget, createdAt = System.currentTimeMillis()))
                            runOnUiThread {
                                Toast.makeText(this, R.string.goal_saved, Toast.LENGTH_SHORT).show()
                                renderGoals()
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
                showDashboardContent(scroll)
            }
        }
    }

    private fun renderTips() {
        toolbarTitle.text = getString(R.string.tab_tips)
        val (scroll, column) = createScrollColumn()
        addView(column, textView(getString(R.string.tips_intro), 14f, color = mutedColor()), bottom = 16)
        val titles = resources.getStringArray(R.array.hydration_tip_titles)
        val descriptions = resources.getStringArray(R.array.hydration_tip_descriptions)
        titles.indices.forEach { index ->
            val card = cardColumn()
            addView(card, textView(titles[index], 17f, true), bottom = 6)
            addView(card, textView(descriptions[index], 14f, color = mutedColor()), bottom = 12)
            addView(card, textButton(getString(R.string.share_tip)) {
                shareTip("${titles[index]}\n\n${descriptions[index]}")
            })
            addCard(column, card)
        }
        addView(column, secondaryButton(getString(R.string.read_more)) {
            startActivity(Intent(Intent.ACTION_VIEW, getString(R.string.article_url).toUri()))
        }, bottom = 12)
        showContent(scroll)
    }

    private fun renderProfile() {
        val currentProfile = profile ?: run {
            showAuth(signUp = false)
            return
        }
        showLoading()
        databaseExecutor.execute {
            val target = dao.getLatestGoal()?.targetMl ?: DEFAULT_GOAL_ML
            runOnUiThread {
                if (selectedTab != R.id.nav_profile || profile == null) return@runOnUiThread
                val (scroll, column) = createScrollColumn()
                val accountCard = cardColumn()
                addView(accountCard, textView(currentProfile.name, 22f, true), bottom = 4)
                addView(accountCard, textView(currentProfile.email, 14f, color = mutedColor()), bottom = 12)
                addView(accountCard, textView(getString(
                    R.string.birth_date_value,
                    formatDate(currentProfile.birthDateMillis)
                ), 14f))
                addCard(column, accountCard)

                val reminderCard = cardColumn()
                addView(reminderCard, textView(getString(R.string.reminders), 17f, true), bottom = 4)
                addView(reminderCard, textView(getString(R.string.reminders_description), 14f, color = mutedColor()), bottom = 10)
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
                addView(reminderCard, reminderRow)
                addCard(column, reminderCard)

                val goalCard = cardColumn()
                addView(goalCard, textView(getString(R.string.current_goal), 14f, color = mutedColor()), bottom = 4)
                addView(goalCard, textView(getString(R.string.goal_liters, formatLiters(target)), 20f, true))
                addCard(column, goalCard)
                addView(column, textView(getString(R.string.local_data_note), 13f, color = mutedColor()), bottom = 16)
                addView(column, secondaryButton(getString(R.string.sign_out)) {
                    getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit {
                        putBoolean(KEY_SESSION_ACTIVE, false)
                    }
                    profile = null
                    showAuth(signUp = false)
                })
                showContent(scroll)
            }
        }
    }

    private fun updateReminderPreference(enabled: Boolean) {
        databaseExecutor.execute {
            dao.setRemindersEnabled(enabled)
            runOnUiThread {
                profile = profile?.copy(remindersEnabled = enabled)
                ReminderWorker.setEnabled(this, enabled)
                if (selectedTab == R.id.nav_profile) renderProfile()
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
            dao.insertEntry(HydrationEntry(amountMl = amountMl, loggedAt = System.currentTimeMillis()))
            runOnUiThread {
                Toast.makeText(this, R.string.water_saved, Toast.LENGTH_SHORT).show()
                if (selectedTab == R.id.nav_dashboard) renderDashboard()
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
        scroll.setPadding(scroll.paddingLeft, scroll.paddingTop, scroll.paddingRight, dp(76))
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
            marginEnd = dp(20)
            bottomMargin = dp(18)
        })
        showContent(frame)
    }

    private fun showLoading() {
        val progress = ProgressBar(this).apply { isIndeterminate = true }
        val frame = android.widget.FrameLayout(this)
        frame.addView(progress, android.widget.FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER))
        showContent(frame)
    }

    private fun showContent(view: View) {
        contentContainer.removeAllViews()
        contentContainer.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    private fun createScrollColumn(): Pair<ScrollView, LinearLayout> {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(20))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(column, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return scroll to column
    }

    private fun createLogo(): View {
        val logo = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_water_drop)
            contentDescription = getString(R.string.app_name)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        }
        return logo.also {
            it.layoutParams = LinearLayout.LayoutParams(dp(74), dp(74)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(16)
            }
        }
    }

    private fun cardColumn(): LinearLayout {
        val card = MaterialCardView(this).apply {
            radius = dp(20).toFloat()
            cardElevation = dp(1).toFloat()
            setCardBackgroundColor(Color.WHITE)
            strokeColor = getColor(R.color.card_stroke)
            strokeWidth = dp(1)
            useCompatPadding = true
        }
        val inside = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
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
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = true
    }

    private fun primaryButton(text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(this).apply {
            this.text = text
            isAllCaps = false
            cornerRadius = dp(14)
            minHeight = dp(48)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

    private fun secondaryButton(text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            this.text = text
            isAllCaps = false
            cornerRadius = dp(14)
            minHeight = dp(48)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

    private fun textButton(text: String, onClick: () -> Unit): TextView = textView(text, 14f, true, getColor(R.color.brand_blue)).apply {
        gravity = Gravity.CENTER
        minHeight = dp(44)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun addTextInput(parent: LinearLayout, hint: String, inputType: Int): TextInputEditText {
        val editText = TextInputEditText(this).apply {
            this.inputType = inputType
            isSingleLine = true
            setTextColor(getColor(R.color.ink))
        }
        val inputLayout = TextInputLayout(this).apply {
            this.hint = hint
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            addView(editText, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        parent.addView(inputLayout, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12)
        })
        return editText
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
        val existingParams = child.layoutParams
        val childWidth = if (weight > 0) 0 else existingParams?.width
            ?.takeIf { it != ViewGroup.LayoutParams.MATCH_PARENT && it != ViewGroup.LayoutParams.WRAP_CONTENT }
            ?: ViewGroup.LayoutParams.MATCH_PARENT
        val childHeight = existingParams?.height
            ?.takeIf { it != ViewGroup.LayoutParams.WRAP_CONTENT }
            ?: ViewGroup.LayoutParams.WRAP_CONTENT
        parent.addView(child, LinearLayout.LayoutParams(
            childWidth,
            childHeight,
            weight
        ).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        })
    }

    private fun progressBar(consumed: Int, goal: Int): ProgressBar = ProgressBar(
        this,
        null,
        android.R.attr.progressBarStyleHorizontal
    ).apply {
        max = 100
        progress = percentage(consumed, goal)
        progressTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.brand_blue))
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.card_stroke))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8))
    }

    private fun space(heightDp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(heightDp))
    }

    private fun percentage(consumed: Int, goal: Int): Int =
        ((consumed.toFloat() / goal.coerceAtLeast(1)) * 100).toInt().coerceIn(0, 100)

    private fun formatLiters(amountMl: Int): String =
        String.format(Locale.getDefault(), "%.1f", amountMl / 1000f)

    private fun formatDate(timeMillis: Long): String =
        java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, Locale.getDefault()).format(timeMillis)

    private fun formatDate(date: LocalDate): String =
        java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, Locale.getDefault())
            .format(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())

    private fun formatTime(timeMillis: Long): String =
        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, Locale.getDefault()).format(timeMillis)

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

    companion object {
        private const val PREFERENCES_NAME = "aquapulse_preferences"
        private const val KEY_ONBOARDING_COMPLETE = "onboarding_complete"
        private const val KEY_SESSION_ACTIVE = "session_active"
        private const val DEFAULT_GOAL_ML = 2_000
        private const val MIN_GOAL_ML = 250
        private const val MAX_GOAL_ML = 10_000
        private const val MIN_ENTRY_ML = 1
        private const val MAX_ENTRY_ML = 3_000
    }
}
