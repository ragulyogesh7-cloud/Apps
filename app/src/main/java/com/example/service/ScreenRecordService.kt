package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.room.Room
import com.example.MainActivity
import com.example.data.ActivityLogEntity
import com.example.data.AppDatabase
import com.example.data.RecordingEntity
import com.example.data.SettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScreenRecordService : Service() {
    private val TAG = "ScreenRecordService"

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)

    private lateinit var settings: SettingsManager
    private lateinit var db: AppDatabase
    private var mediaProjectionManager: MediaProjectionManager? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaRecorder: MediaRecorder? = null
    private var connectivityManager: ConnectivityManager? = null

    private var loopJob: Job? = null
    private var isRecordingActive = false
    private var currentOutputFile: File? = null
    private val isSyncing = java.util.concurrent.atomic.AtomicBoolean(false)

    // Projection metrics
    private var projectionResultCode = 0
    private var projectionResultData: Intent? = null
    private var screenWidth = 720
    private var screenHeight = 1280
    private var screenDpi = 320

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            super.onAvailable(network)
            Log.d(TAG, "Network became available. Triggering offline sync.")
            isInternetAvailable.value = true
            serviceScope.launch {
                logActivity("Network Available", "Internet connection restored. Syncing pending recordings.")
                uploadPendingFiles()
            }
        }

        override fun onLost(network: Network) {
            super.onLost(network)
            Log.d(TAG, "Network connection lost.")
            isInternetAvailable.value = false
            serviceScope.launch {
                logActivity("Network Interrupted", "Internet connection lost. Recordings will be saved offline.")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        serviceInstance = this
        settings = SettingsManager(this)
        db = Room.databaseBuilder(applicationContext, AppDatabase::class.java, "loop_recorder.db")
            .fallbackToDestructiveMigration()
            .build()
        mediaProjectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        // Initial internet check
        isInternetAvailable.value = checkNetworkStatus()

        // Register connectivity callbacks
        val networkRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        connectivityManager?.registerNetworkCallback(networkRequest, networkCallback)

        createNotificationChannel()
    }

    private fun checkNetworkStatus(): Boolean {
        val activeNetwork = connectivityManager?.activeNetwork ?: return false
        val capabilities = connectivityManager?.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        Log.d(TAG, "onStartCommand action: $action")

        if (action == ACTION_STOP) {
            stopRecordingSession()
            stopSelf()
            return START_NOT_STICKY
        }

        // Parse metrics and results
        projectionResultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        projectionResultData = intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        screenWidth = intent?.getIntExtra(EXTRA_WIDTH, 720) ?: 720
        screenHeight = intent?.getIntExtra(EXTRA_HEIGHT, 1280) ?: 1280
        screenDpi = intent?.getIntExtra(EXTRA_DPI, 320) ?: 320

        // Start Foreground Notification
        val notification = createNotification("Initializing Screen Recorder...")
        startForeground(NOTIFICATION_ID, notification)

        startRecordingSession()

        return START_STICKY
    }

    private fun startRecordingSession() {
        if (isRecordingActive) return
        isRecordingActive = true
        isRecording.value = true
        settings.isSessionActive = true

        serviceScope.launch {
            logActivity("Session Started", "Continuous ${settings.intervalMinutes}m loop initiated.")
        }

        startLoop()
    }

    private fun startLoop() {
        loopJob?.cancel()
        loopJob = serviceScope.launch {
            while (isRecordingActive && isActive) {
                val intervalMs = settings.intervalMinutes * 60 * 1000L
                val startTime = System.currentTimeMillis()

                try {
                    startRecordingStep()
                } catch (e: Exception) {
                    Log.e(TAG, "Error starting recording step: ${e.message}")
                    logActivity("Recorder Error", "Failed to start capture: ${e.message}")
                    // Sleep a bit and retry
                    delay(5000)
                    continue
                }

                // Update countdown
                while (isRecordingActive && isActive) {
                    val elapsed = System.currentTimeMillis() - startTime
                    val remaining = intervalMs - elapsed
                    if (remaining <= 0) break

                    countdownSecondsLeft.value = (remaining / 1000).toInt()
                    delay(1000)
                }

                try {
                    stopRecordingStep()
                } catch (e: Exception) {
                    Log.e(TAG, "Error stopping recording step: ${e.message}")
                }

                // Try to send pending records
                uploadPendingFiles()
            }
        }
    }

    private suspend fun startRecordingStep() {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val fileName = "record_$timestamp.mp4"
        val outputDir = File(getExternalFilesDir(null), "recordings").apply { mkdirs() }
        val outputFile = File(outputDir, fileName)
        currentOutputFile = outputFile
        currentRecordingFile.value = fileName

        Log.d(TAG, "Starting recording step: ${outputFile.absolutePath}")
        updateNotification("Recording active: $fileName")

        if (settings.isSimulationMode) {
            // Write a simulated mock video file
            logActivity("Recording Started", "Capturing simulated screen to $fileName")
            // Write a tiny placeholder (simulate video metadata and progress)
            serviceScope.launch {
                try {
                    outputFile.writeText("SIMULATED SCREEN RECORDING FILE\nTimestamp: $timestamp\nResolution: ${screenWidth}x${screenHeight}\nInterval: ${settings.intervalMinutes}m")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to write simulated file", e)
                }
            }
        } else {
            // Real screen recording using MediaRecorder and MediaProjection
            if (projectionResultData == null) {
                throw IllegalStateException("MediaProjection permission result data is missing. Please restart and accept permissions.")
            }

            logActivity("Recording Started", "Capturing live screen to $fileName")

            setupMediaRecorder(outputFile)
            mediaRecorder?.start()

            val mediaProjectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = mediaProjectionManager.getMediaProjection(projectionResultCode, projectionResultData!!) 
                ?: throw IllegalStateException("Failed to retrieve MediaProjection instance.")
            
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    Log.d(TAG, "MediaProjection stopped")
                }
            }, Handler(Looper.getMainLooper()))
            
            mediaProjection = mp
            
            virtualDisplay = mp.createVirtualDisplay(
                "ScreenRecord",
                screenWidth,
                screenHeight,
                screenDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                mediaRecorder?.surface,
                null,
                null
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun setupMediaRecorder(file: File) {
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            MediaRecorder()
        }

        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        if (settings.enableAudio) {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
        }

        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        recorder.setOutputFile(file.absolutePath)
        recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        if (settings.enableAudio) {
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        }

        recorder.setVideoSize(screenWidth, screenHeight)
        recorder.setVideoFrameRate(30)
        recorder.setVideoEncodingBitRate(1500000) // 1.5 Mbps is clean and lightweight

        recorder.prepare()
        mediaRecorder = recorder
    }

    private suspend fun stopRecordingStep() {
        val file = currentOutputFile
        currentOutputFile = null
        currentRecordingFile.value = null

        if (file == null || !file.exists()) {
            Log.e(TAG, "No active recording file to stop")
            return
        }

        Log.d(TAG, "Stopping recording step: ${file.name}")

        if (settings.isSimulationMode) {
            // Append some dummy data to make it look realistic in size
            try {
                // Let's inflate file to a realistic size e.g. 100KB for simulated testing
                val dummyBytes = ByteArray(1024 * 50) { 0x30 } // 50 KB dummy video contents
                file.appendBytes(dummyBytes)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to size simulated file", e)
            }
        } else {
            // Real capture teardown
            try {
                mediaRecorder?.stop()
            } catch (e: Exception) {
                Log.e(TAG, "MediaRecorder stop failed: ${e.message}")
            } finally {
                mediaRecorder?.release()
                mediaRecorder = null
            }

            try {
                virtualDisplay?.release()
                virtualDisplay = null
            } catch (e: Exception) {
                Log.e(TAG, "VirtualDisplay release failed: ${e.message}")
            }

            try {
                mediaProjection?.stop()
                mediaProjection = null
            } catch (e: Exception) {
                Log.e(TAG, "MediaProjection stop failed: ${e.message}")
            }
        }

        // Save to database
        withContext(Dispatchers.IO) {
            val record = RecordingEntity(
                filePath = file.absolutePath,
                fileName = file.name,
                sizeBytes = file.length(),
                createdAt = System.currentTimeMillis(),
                status = "PENDING"
            )
            val id = db.recordingDao().insert(record)
            logActivity("Recording Saved", "Captured ${file.name} (${formatBytes(file.length())}). Queued for delivery.")
            Log.d(TAG, "Saved pending recording to database with ID: $id")
        }
    }

    private fun uploadPendingFiles() {
        if (!checkNetworkStatus()) {
            Log.d(TAG, "Internet is unavailable. Skipping upload.")
            isInternetAvailable.value = false
            return
        }
        isInternetAvailable.value = true

        if (!isSyncing.compareAndSet(false, true)) {
            Log.d(TAG, "Upload already in progress. Skipping duplicate run.")
            return
        }

        serviceScope.launch {
            try {
                val pending = db.recordingDao().getPendingRecordings()
                if (pending.isEmpty()) return@launch

                Log.d(TAG, "Found ${pending.size} pending recordings to send via email.")
                logActivity("Syncing Started", "Sending ${pending.size} pending recordings via SMTP.")

                for (recording in pending) {
                    val file = File(recording.filePath)
                    if (!file.exists()) {
                        Log.e(TAG, "Recording file does not exist on disk: ${recording.filePath}")
                        db.recordingDao().delete(recording)
                        continue
                    }

                    if (!settings.isSmtpConfigured()) {
                        Log.w(TAG, "SMTP is not configured. Cannot send email.")
                        db.recordingDao().updateStatus(recording.id, "FAILED", "SMTP Settings not configured.")
                        logActivity("Sync Blocked", "SMTP credentials missing. Configure settings to deliver ${recording.fileName}.")
                        break
                    }

                    updateNotification("Sending: ${recording.fileName}")
                    val recipientMail = settings.senderEmail.ifEmpty { settings.smtpUser }
                    logActivity("Sending Mail", "Uploading ${recording.fileName} to $recipientMail")

                    val subject = "Loop Recorder: Capture ${recording.fileName}"
                    val body = """
                        Hi,
                        
                        Here is your automated continuous screen recording.
                        
                        File Info:
                        - Name: ${recording.fileName}
                        - Capture Date: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(recording.createdAt))}
                        - File Size: ${formatBytes(recording.sizeBytes)}
                        - Capture Duration: ${settings.intervalMinutes} minutes
                        - Delivery Timestamp: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}
                        
                        Best regards,
                        Loop Recorder App
                    """.trimIndent()

                    val result = EmailSender.sendEmailWithAttachment(
                        context = this@ScreenRecordService,
                        settings = settings,
                        subject = subject,
                        body = body,
                        attachmentFile = file
                    )

                    if (result.isSuccess) {
                        Log.d(TAG, "Email sent successfully for ${recording.fileName}. Deleting local file.")
                        logActivity("Mail Delivered", "Successfully sent ${recording.fileName}. Disk space cleared.")
                        
                        // Auto-delete on successful send!
                        if (file.exists()) {
                            file.delete()
                        }
                        db.recordingDao().delete(recording)
                    } else {
                        val errorMsg = result.exceptionOrNull()?.message ?: "Unknown SMTP error"
                        Log.e(TAG, "Failed to send email for ${recording.fileName}: $errorMsg")
                        logActivity("Delivery Failed", "Failed to send ${recording.fileName}: $errorMsg")
                        db.recordingDao().updateStatus(recording.id, "FAILED", errorMsg)
                    }
                }

                updateNotification("Active recording loop running.")
            } finally {
                isSyncing.set(false)
            }
        }
    }

    private fun stopRecordingSession() {
        if (!isRecordingActive) return
        isRecordingActive = false
        isRecording.value = false
        settings.isSessionActive = false
        countdownSecondsLeft.value = 0
        currentRecordingFile.value = null

        loopJob?.cancel()

        try {
            runBlocking {
                stopRecordingStep()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error during session stop: ${e.message}")
        }

        serviceScope.launch {
            logActivity("Session Stopped", "Loop paused. Stored pending items remain cached offline.")
        }

        stopForeground(true)
    }

    private suspend fun logActivity(title: String, message: String) {
        val type = when {
            title.contains("Error", true) || title.contains("Failed", true) -> "ERROR"
            title.contains("Delivered", true) || title.contains("Success", true) -> "SUCCESS"
            title.contains("Interrupted", true) || title.contains("Blocked", true) -> "WARNING"
            else -> "INFO"
        }
        val log = ActivityLogEntity(
            timestamp = System.currentTimeMillis(),
            type = type,
            message = "[$title] $message"
        )
        db.activityLogDao().insert(log)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Loop Screen Recorder Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Monitors and records your screen in continuous 20-minute intervals."
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(content: String): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Loop Screen Recorder")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(content: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, createNotification(content))
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
        return String.format(Locale.US, "%.1f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        connectivityManager?.unregisterNetworkCallback(networkCallback)
        stopRecordingSession()
        serviceInstance = null
        serviceJob.cancel()
        super.onDestroy()
    }
}

// Global constants
const val CHANNEL_ID = "screen_record_channel"
const val NOTIFICATION_ID = 2026

const val ACTION_START = "START_RECORDING_SESSION"
const val ACTION_STOP = "STOP_RECORDING_SESSION"

const val EXTRA_RESULT_CODE = "projection_result_code"
const val EXTRA_RESULT_DATA = "projection_result_data"
const val EXTRA_WIDTH = "projection_width"
const val EXTRA_HEIGHT = "projection_height"
const val EXTRA_DPI = "projection_dpi"

// Expose states globally for easy Compose tracking
val isRecording = MutableStateFlow(false)
val countdownSecondsLeft = MutableStateFlow(0)
val currentRecordingFile = MutableStateFlow<String?>(null)
val isInternetAvailable = MutableStateFlow(true)
var serviceInstance: ScreenRecordService? = null
