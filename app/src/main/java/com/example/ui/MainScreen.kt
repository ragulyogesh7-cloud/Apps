package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import com.example.data.ActivityLogEntity
import com.example.data.AppDatabase
import com.example.data.RecordingEntity
import com.example.data.SettingsManager
import com.example.service.ACTION_START
import com.example.service.ACTION_STOP
import com.example.service.EXTRA_DPI
import com.example.service.EXTRA_HEIGHT
import com.example.service.EXTRA_RESULT_CODE
import com.example.service.EXTRA_RESULT_DATA
import com.example.service.EXTRA_WIDTH
import com.example.service.EmailSender
import com.example.service.ScreenRecordService
import com.example.service.countdownSecondsLeft
import com.example.service.currentRecordingFile
import com.example.service.isInternetAvailable
import com.example.service.isRecording
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Custom design theme colors from the "Sophisticated Dark" specs
val DarkBackground = Color(0xFF1C1B1F)
val DarkContainer = Color(0xFF2B2930)
val DarkBorder = Color(0xFF49454F)
val LightAccent = Color(0xFFE6E1E5)
val SecondaryAccent = Color(0xFF938F99)
val PrimaryPurple = Color(0xFFD0BCFF)
val ButtonBackground = Color(0xFFEADDFF)
val ButtonText = Color(0xFF21005D)

// Error banner colors
val ErrorBackground = Color(0xFF31111D)
val ErrorBorder = Color(0xFF8C1D18)
val ErrorText = Color(0xFFF2B8B5)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val settings = SettingsManager(application)
    val db = Room.databaseBuilder(application, AppDatabase::class.java, "loop_recorder.db")
        .fallbackToDestructiveMigration()
        .build()

    val logs = MutableStateFlow<List<ActivityLogEntity>>(emptyList())
    val recordings = MutableStateFlow<List<RecordingEntity>>(emptyList())

    init {
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            val logsList = db.activityLogDao().getRecent()
            val recList = db.recordingDao().getAll()
            logs.value = logsList
            recordings.value = recList
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            db.activityLogDao().clear()
            // Log action
            db.activityLogDao().insert(
                ActivityLogEntity(
                    timestamp = System.currentTimeMillis(),
                    type = "INFO",
                    message = "[Logs Cleared] Clear logs action triggered by user."
                )
            )
            refreshAll()
        }
    }

    fun deleteRecording(recording: RecordingEntity) {
        viewModelScope.launch {
            val file = File(recording.filePath)
            if (file.exists()) {
                file.delete()
            }
            db.recordingDao().delete(recording)
            // Log action
            db.activityLogDao().insert(
                ActivityLogEntity(
                    timestamp = System.currentTimeMillis(),
                    type = "INFO",
                    message = "[File Deleted] Deleted local record ${recording.fileName}."
                )
            )
            refreshAll()
        }
    }

    fun forceSendRecording(context: Context, recording: RecordingEntity) {
        viewModelScope.launch {
            if (!settings.isSmtpConfigured()) {
                db.activityLogDao().insert(
                    ActivityLogEntity(
                        timestamp = System.currentTimeMillis(),
                        type = "ERROR",
                        message = "[Upload Blocked] SMTP settings missing. Configure credentials to force send."
                    )
                )
                refreshAll()
                return@launch
            }

            val file = File(recording.filePath)
            if (!file.exists()) {
                db.activityLogDao().insert(
                    ActivityLogEntity(
                        timestamp = System.currentTimeMillis(),
                        type = "ERROR",
                        message = "[Upload Error] Target file ${recording.fileName} was missing from local storage."
                    )
                )
                db.recordingDao().delete(recording)
                refreshAll()
                return@launch
            }

            db.activityLogDao().insert(
                ActivityLogEntity(
                    timestamp = System.currentTimeMillis(),
                    type = "INFO",
                    message = "[Force Upload] Sending ${recording.fileName} directly."
                )
            )
            refreshAll()

            // Run in Dispatchers.IO
            withContext(Dispatchers.IO) {
                val result = EmailSender.sendEmailWithAttachment(
                    context = context,
                    settings = settings,
                    subject = "Manual Delivery: ${recording.fileName}",
                    body = "Manual delivery of Loop Recorder file. Captured on ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(recording.createdAt))}",
                    attachmentFile = file
                )

                if (result.isSuccess) {
                    if (file.exists()) {
                        file.delete()
                    }
                    db.recordingDao().delete(recording)
                    db.activityLogDao().insert(
                        ActivityLogEntity(
                            timestamp = System.currentTimeMillis(),
                            type = "SUCCESS",
                            message = "[Manual Delivered] Force upload of ${recording.fileName} succeeded."
                        )
                    )
                } else {
                    val errorMsg = result.exceptionOrNull()?.message ?: "Unknown SMTP error"
                    db.recordingDao().updateStatus(recording.id, "FAILED", errorMsg)
                    db.activityLogDao().insert(
                        ActivityLogEntity(
                            timestamp = System.currentTimeMillis(),
                            type = "ERROR",
                            message = "[Manual Failed] Force send ${recording.fileName} failed: $errorMsg"
                        )
                    )
                }
            }
            refreshAll()
        }
    }
}

@Composable
fun MainScreen(activity: ComponentActivity) {
    val context = LocalContext.current
    val viewModel: MainViewModel = viewModel()
    
    val recordingActive by isRecording.collectAsState()
    val secondsLeft by countdownSecondsLeft.collectAsState()
    val activeFileName by currentRecordingFile.collectAsState()
    val onlineStatus by isInternetAvailable.collectAsState()

    val logList by viewModel.logs.collectAsState()
    val recordingList by viewModel.recordings.collectAsState()

    var activeTab by remember { mutableStateOf("recorder") } // "recorder", "library", "activity"
    var showSettingsDialog by remember { mutableStateOf(false) }

    // Screen projector launcher
    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK && result.data != null) {
            // Get screen metrics
            val metrics = context.resources.displayMetrics
            val width = metrics.widthPixels
            val height = metrics.heightPixels
            val dpi = metrics.densityDpi

            val serviceIntent = Intent(context, ScreenRecordService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, result.resultCode)
                putExtra(EXTRA_RESULT_DATA, result.data)
                putExtra(EXTRA_WIDTH, width)
                putExtra(EXTRA_HEIGHT, height)
                putExtra(EXTRA_DPI, dpi)
            }
            context.startForegroundService(serviceIntent)
            viewModel.refreshAll()
        } else {
            // Log permission failure
            viewModel.refreshAll()
        }
    }

    var isUnlocked by rememberSaveable { mutableStateOf(false) }

    // Periodically refresh data while visible
    LaunchedEffect(activeTab, recordingActive, isUnlocked) {
        while (isUnlocked) {
            viewModel.refreshAll()
            delay(5000)
        }
    }

    if (!isUnlocked) {
        CalculatorScreen(onUnlock = { isUnlocked = true })
    } else {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = DarkBackground,
            bottomBar = {
                BottomNavigationBar(activeTab = activeTab, onTabSelected = { activeTab = it })
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Header Section
                HeaderArea(
                    onlineStatus = onlineStatus,
                    onSettingsClick = { showSettingsDialog = true },
                    onLockClick = { isUnlocked = false }
                )

                // Content Area based on Tab
                Box(modifier = Modifier.weight(1f)) {
                    when (activeTab) {
                        "recorder" -> RecorderTab(
                            recordingActive = recordingActive,
                            secondsLeft = secondsLeft,
                            activeFileName = activeFileName,
                            onlineStatus = onlineStatus,
                            settings = viewModel.settings,
                            pendingCount = recordingList.filter { it.status == "PENDING" || it.status == "FAILED" }.size,
                            onSettingsClick = { showSettingsDialog = true },
                            onToggleRecording = {
                                if (recordingActive) {
                                    // Stop recording service
                                    val intent = Intent(context, ScreenRecordService::class.java).apply {
                                        action = ACTION_STOP
                                    }
                                    context.startService(intent)
                                    viewModel.refreshAll()
                                } else {
                                    // Start recording service
                                    if (viewModel.settings.isSimulationMode) {
                                        // Start immediately without projection prompt in simulation mode
                                        val intent = Intent(context, ScreenRecordService::class.java).apply {
                                            action = ACTION_START
                                        }
                                        context.startForegroundService(intent)
                                        viewModel.refreshAll()
                                    } else {
                                        // Live mode - prompt for projection
                                        val mediaProjectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                        val intent = mediaProjectionManager.createScreenCaptureIntent()
                                        projectionLauncher.launch(intent)
                                    }
                                }
                            }
                        )
                        "library" -> LibraryTab(
                            recordings = recordingList,
                            onDelete = { viewModel.deleteRecording(it) },
                            onForceUpload = { viewModel.forceSendRecording(context, it) }
                        )
                        "activity" -> ActivityTab(
                            logs = logList,
                            onClearLogs = { viewModel.clearLogs() }
                        )
                    }
                }
            }
        }

        if (showSettingsDialog) {
            SettingsDialog(
                settings = viewModel.settings,
                onDismiss = {
                    showSettingsDialog = false
                    viewModel.refreshAll()
                }
            )
        }
    }
}

@Composable
fun HeaderArea(
    onlineStatus: Boolean,
    onSettingsClick: () -> Unit,
    onLockClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "Loop Recorder",
                color = LightAccent,
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.testTag("app_title")
            )
            Text(
                text = "Continuous 20m Capture",
                color = SecondaryAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Online/Offline tag
            Row(
                modifier = Modifier
                    .background(DarkContainer, RoundedCornerShape(20.dp))
                    .border(1.dp, DarkBorder, RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (onlineStatus) Color(0xFF81C784) else Color(0xFFFFB4AB))
                )
                Text(
                    text = if (onlineStatus) "ONLINE" else "OFFLINE",
                    color = if (onlineStatus) Color(0xFF81C784) else Color(0xFFFFB4AB),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }

            // Settings Button
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(DarkBorder)
                    .clickable { onSettingsClick() }
                    .testTag("settings_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Open Settings",
                    tint = PrimaryPurple,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Lock Button
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(DarkBorder)
                    .clickable { onLockClick() }
                    .testTag("lock_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Lock App",
                    tint = Color(0xFFFFB4AB),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun RecorderTab(
    recordingActive: Boolean,
    secondsLeft: Int,
    activeFileName: String?,
    onlineStatus: Boolean,
    settings: SettingsManager,
    pendingCount: Int,
    onSettingsClick: () -> Unit,
    onToggleRecording: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        // Timer Progress circle
        Box(
            modifier = Modifier.size(240.dp),
            contentAlignment = Alignment.Center
        ) {
            // Background track
            CircularProgressIndicator(
                progress = { 1.0f },
                modifier = Modifier.fillMaxSize(),
                color = DarkBorder,
                strokeWidth = 6.dp
            )

            // Dynamic progress fill
            if (recordingActive && settings.intervalMinutes > 0) {
                val totalSeconds = settings.intervalMinutes * 60
                val progress = if (totalSeconds > 0) secondsLeft.toFloat() / totalSeconds.toFloat() else 0f
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxSize(),
                    color = PrimaryPurple,
                    strokeWidth = 6.dp
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = if (recordingActive) formatSeconds(secondsLeft) else "--:--",
                    color = LightAccent,
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Light,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testTag("timer_display")
                )
                Text(
                    text = if (recordingActive) "Until Next Send" else "Interval: ${settings.intervalMinutes}m",
                    color = SecondaryAccent,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            // REC Pulse Badge
            if (recordingActive) {
                val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                val pulseAlpha by infiniteTransition.animateFloat(
                    initialValue = 0.4f,
                    targetValue = 1.0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1000),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "pulse_alpha"
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 16.dp, end = 16.dp)
                        .alpha(pulseAlpha)
                        .background(DarkBackground, RoundedCornerShape(12.dp))
                        .border(1.dp, DarkBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color.Red)
                        )
                        Text(
                            text = "REC",
                            color = LightAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Active File Indicator
        if (recordingActive && activeFileName != null) {
            Text(
                text = "Capturing: $activeFileName",
                color = PrimaryPurple,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            )
        } else {
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Bento-style Grid Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Card 1: Destination
            Card(
                modifier = Modifier
                    .weight(1f)
                    .height(110.dp)
                    .clickable { onSettingsClick() }
                    .testTag("destination_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = DarkContainer),
                border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(
                        imageVector = Icons.Default.Email,
                        contentDescription = "Mail",
                        tint = PrimaryPurple,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(text = "Destination", color = SecondaryAccent, fontSize = 11.sp)
                        Text(
                            text = settings.receiverEmail.ifEmpty { "Not Configured" },
                            color = LightAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Card 2: Pending Cache
            Card(
                modifier = Modifier
                    .weight(1f)
                    .height(110.dp)
                    .testTag("pending_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = DarkContainer),
                border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(
                        imageVector = Icons.Default.List,
                        contentDescription = "Pending Files",
                        tint = PrimaryPurple,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(text = "Unsent Offline", color = SecondaryAccent, fontSize = 11.sp)
                        Text(
                            text = if (pendingCount == 1) "1 Recording" else "$pendingCount Recordings",
                            color = LightAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Connection interrupted notice / Warning banner
        AnimatedVisibility(visible = !onlineStatus || !settings.isSmtpConfigured()) {
            val isSmtpMissing = !settings.isSmtpConfigured()
            val bannerBg = if (isSmtpMissing) ErrorBackground else ErrorBackground
            val bannerBorder = if (isSmtpMissing) ErrorBorder else ErrorBorder
            val bannerText = if (isSmtpMissing) ErrorText else ErrorText

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bannerBg, RoundedCornerShape(16.dp))
                    .border(1.dp, bannerBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = "Attention",
                    tint = bannerText,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = if (isSmtpMissing) "SMTP Configuration Missing" else "Network Interrupted",
                        color = bannerText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = if (isSmtpMissing) {
                            "Provide SMTP credentials in settings to allow email delivery of screen records."
                        } else {
                            "Saving recordings to internal storage. Automatic upload will resume when connection returns."
                        },
                        color = bannerText.copy(alpha = 0.8f),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Main CTA button
        Button(
            onClick = onToggleRecording,
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .testTag("action_button"),
            shape = RoundedCornerShape(30.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (recordingActive) Color(0xFFF2B8B5) else ButtonBackground,
                contentColor = if (recordingActive) Color(0xFF601410) else ButtonText
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (recordingActive) Icons.Default.Close else Icons.Default.PlayArrow,
                    contentDescription = if (recordingActive) "Stop" else "Start",
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = if (recordingActive) "Stop Recording Session" else "Start Recording Session",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun LibraryTab(
    recordings: List<RecordingEntity>,
    onDelete: (RecordingEntity) -> Unit,
    onForceUpload: (RecordingEntity) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
    ) {
        Text(
            text = "Saved Archives",
            color = LightAccent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        if (recordings.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.List,
                        contentDescription = "Empty",
                        tint = SecondaryAccent,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "No stored recordings",
                        color = SecondaryAccent,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(recordings) { recording ->
                    RecordingItemRow(
                        recording = recording,
                        onDelete = { onDelete(recording) },
                        onForceUpload = { onForceUpload(recording) }
                    )
                }
            }
        }
    }
}

@Composable
fun RecordingItemRow(
    recording: RecordingEntity,
    onDelete: () -> Unit,
    onForceUpload: () -> Unit
) {
    val dateStr = SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()).format(Date(recording.createdAt))
    val sizeStr = formatBytes(recording.sizeBytes)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkContainer, RoundedCornerShape(16.dp))
            .border(1.dp, DarkBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = recording.fileName,
                color = LightAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = dateStr, color = SecondaryAccent, fontSize = 11.sp)
                Text(text = sizeStr, color = SecondaryAccent, fontSize = 11.sp)
            }

            // Status Badge
            Row(
                modifier = Modifier.padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            when (recording.status) {
                                "PENDING" -> Color(0xFFFFB74D)
                                "FAILED" -> Color(0xFFEF5350)
                                else -> Color(0xFF81C784)
                            }
                        )
                )
                Text(
                    text = recording.status,
                    color = when (recording.status) {
                        "PENDING" -> Color(0xFFFFB74D)
                        "FAILED" -> Color(0xFFEF5350)
                        else -> Color(0xFF81C784)
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )

                if (recording.errorMessage != null) {
                    Text(
                        text = "- ${recording.errorMessage}",
                        color = ErrorText,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Upload Button
            IconButton(onClick = onForceUpload) {
                Icon(
                    imageVector = Icons.Default.Send,
                    contentDescription = "Force Send",
                    tint = PrimaryPurple,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Delete Button
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete",
                    tint = Color(0xFFEF5350),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun ActivityTab(
    logs: List<ActivityLogEntity>,
    onClearLogs: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "System Activity Logs",
                color = LightAccent,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium
            )

            TextButton(
                onClick = onClearLogs,
                colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFEF5350))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(imageVector = Icons.Default.Delete, contentDescription = "Clear", modifier = Modifier.size(14.dp))
                    Text(text = "Clear Logs", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (logs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Empty",
                        tint = SecondaryAccent,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "Logs are currently empty",
                        color = SecondaryAccent,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(logs) { log ->
                    LogItemRow(log = log)
                }
            }
        }
    }
}

@Composable
fun LogItemRow(log: ActivityLogEntity) {
    val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(log.timestamp))
    val badgeColor = when (log.type) {
        "SUCCESS" -> Color(0xFF81C784)
        "ERROR" -> Color(0xFFEF5350)
        "WARNING" -> Color(0xFFFFB74D)
        else -> PrimaryPurple
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkContainer.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .border(1.dp, DarkBorder.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = timeStr,
            color = SecondaryAccent,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(top = 2.dp)
        )

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .background(badgeColor.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = log.type,
                        color = badgeColor,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                }
            }

            Text(
                text = log.message,
                color = LightAccent,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
fun BottomNavigationBar(
    activeTab: String,
    onTabSelected: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkBackground)
            .border(androidx.compose.foundation.BorderStroke(1.dp, DarkBorder))
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BottomNavigationItem(
            icon = Icons.Default.PlayArrow,
            label = "Recorder",
            active = activeTab == "recorder",
            onClick = { onTabSelected("recorder") },
            modifier = Modifier.testTag("nav_recorder")
        )
        BottomNavigationItem(
            icon = Icons.Default.List,
            label = "Library",
            active = activeTab == "library",
            onClick = { onTabSelected("library") },
            modifier = Modifier.testTag("nav_library")
        )
        BottomNavigationItem(
            icon = Icons.Default.Info,
            label = "Activity",
            active = activeTab == "activity",
            onClick = { onTabSelected("activity") },
            modifier = Modifier.testTag("nav_activity")
        )
    }
}

@Composable
fun BottomNavigationItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .alpha(if (active) 1.0f else 0.6f)
            .clickable { onClick() }
            .width(64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .width(48.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (active) DarkBorder else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) PrimaryPurple else LightAccent,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = label,
            color = LightAccent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun SettingsDialog(
    settings: SettingsManager,
    onDismiss: () -> Unit
) {
    var host by remember { mutableStateOf(settings.smtpHost) }
    var port by remember { mutableStateOf(settings.smtpPort) }
    var user by remember { mutableStateOf(settings.smtpUser) }
    var pass by remember { mutableStateOf(settings.smtpPass) }
    var sender by remember { mutableStateOf(settings.senderEmail) }
    var receiver by remember { mutableStateOf(settings.receiverEmail) }
    var interval by remember { mutableStateOf(settings.intervalMinutes.toString()) }
    var audioEnabled by remember { mutableStateOf(settings.enableAudio) }
    var simulationMode by remember { mutableStateOf(settings.isSimulationMode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkContainer,
        title = {
            Text(
                text = "Configure Loop Recorder",
                color = LightAccent,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = "SMTP Delivery Settings",
                        color = PrimaryPurple,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                item {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("SMTP Host") },
                        colors = outlinedTextFieldColors(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("settings_smtp_host")
                    )
                }

                item {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it },
                        label = { Text("SMTP Port (e.g. 465 or 587)") },
                        colors = outlinedTextFieldColors(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item {
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        label = { Text("SMTP Username") },
                        colors = outlinedTextFieldColors(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("settings_smtp_user")
                    )
                }

                item {
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("SMTP Password (or App Password)") },
                        colors = outlinedTextFieldColors(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().testTag("settings_smtp_pass")
                    )
                }

                item {
                    OutlinedTextField(
                        value = sender,
                        onValueChange = { sender = it },
                        label = { Text("Sender Email (Defaults to Username)") },
                        colors = outlinedTextFieldColors(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item {
                    OutlinedTextField(
                        value = receiver,
                        onValueChange = { receiver = it },
                        label = { Text("Receiver Email (Inbox)") },
                        colors = outlinedTextFieldColors(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth().testTag("settings_receiver_email")
                    )
                }

                item {
                    Text(
                        text = "Recorder Options",
                        color = PrimaryPurple,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                    )
                }

                item {
                    OutlinedTextField(
                        value = interval,
                        onValueChange = { interval = it },
                        label = { Text("Loop Recording Interval (Minutes)") },
                        colors = outlinedTextFieldColors(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().testTag("settings_interval")
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "Enable Audio Recording", color = LightAccent, fontSize = 13.sp)
                            Text(text = "Requires microphone permission", color = SecondaryAccent, fontSize = 11.sp)
                        }
                        Switch(
                            checked = audioEnabled,
                            onCheckedChange = { audioEnabled = it },
                            colors = switchColors()
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "Developer Simulation Mode", color = LightAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(text = "Generates secure mock recording files. Recommended for sandbox testing.", color = SecondaryAccent, fontSize = 11.sp)
                        }
                        Switch(
                            checked = simulationMode,
                            onCheckedChange = { simulationMode = it },
                            colors = switchColors(),
                            modifier = Modifier.testTag("settings_simulation_switch")
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    settings.smtpHost = host
                    settings.smtpPort = port
                    settings.smtpUser = user
                    settings.smtpPass = pass
                    settings.senderEmail = sender
                    settings.receiverEmail = receiver
                    settings.intervalMinutes = interval.toIntOrNull()?.coerceAtLeast(1) ?: 20
                    settings.enableAudio = audioEnabled
                    settings.isSimulationMode = simulationMode
                    onDismiss()
                }
            ) {
                Text("Save", color = PrimaryPurple, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SecondaryAccent)
            }
        }
    )
}

@Composable
fun outlinedTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = LightAccent,
    unfocusedTextColor = LightAccent,
    focusedBorderColor = PrimaryPurple,
    unfocusedBorderColor = DarkBorder,
    focusedLabelColor = PrimaryPurple,
    unfocusedLabelColor = SecondaryAccent,
    cursorColor = PrimaryPurple
)

@Composable
fun switchColors() = SwitchDefaults.colors(
    checkedThumbColor = PrimaryPurple,
    checkedTrackColor = DarkBorder,
    uncheckedThumbColor = SecondaryAccent,
    uncheckedTrackColor = DarkContainer
)

fun formatSeconds(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return String.format(Locale.US, "%02d:%02d", m, s)
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
    return String.format(Locale.US, "%.1f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}
