package com.billguard.app.presentation.scan

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.billguard.app.R
import com.billguard.app.domain.usecase.ScanBillUseCase
import com.billguard.app.presentation.common.DisclaimerBanner
import com.billguard.app.presentation.common.LoadingStateView
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

/** Traverse ContextWrapper chain to find the underlying Activity. */
fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    onBillExtracted: () -> Unit,
    onBack: () -> Unit,
    viewModel: ScanViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scanBillUseCase = remember { ScanBillUseCase() }

    var pendingLaunch by remember { mutableStateOf(false) }
    var errorDialog by remember { mutableStateOf<String?>(null) }

    // --- Activity result: ML Kit scanner output ---
    val scannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data)
            val pages = scanResult?.pages
            if (!pages.isNullOrEmpty()) {
                val imageUri = pages.first().imageUri
                viewModel.onImageScanned(imageUri, onBillExtracted)
            } else {
                errorDialog = "No pages returned from scanner. Please try again or select from gallery."
            }
        }
    }

    // --- Activity result: Gallery image picker ---
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onImageScanned(uri, onBillExtracted)
        }
    }

    // --- Activity result: Camera permission ---
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingLaunch = true
        } else {
            errorDialog = "Camera permission was not granted. You can still select a bill photo from your gallery."
        }
    }

    fun launchScanner() {
        val activity = context.findActivity()
        if (activity == null) {
            errorDialog = "Cannot access camera at this moment. You can still pick an image from your gallery."
            return
        }
        try {
            val scanner = scanBillUseCase.buildScanner(activity)
            scanner.getStartScanIntent(activity)
                .addOnSuccessListener { intentSender ->
                    try {
                        scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    } catch (launchEx: Exception) {
                        errorDialog = "Failed to open scanner: ${launchEx.localizedMessage ?: "Unknown error"}. Try choosing from gallery."
                    }
                }
                .addOnFailureListener { e ->
                    errorDialog = "Scanner could not be started (${e.localizedMessage ?: "Play Services unavailable"}). You can choose a bill photo from gallery."
                }
        } catch (e: Throwable) {
            errorDialog = "Scanner initialization failed: ${e.localizedMessage ?: "Unknown error"}. You can choose a bill photo from gallery."
        }
    }

    LaunchedEffect(pendingLaunch) {
        if (pendingLaunch) {
            pendingLaunch = false
            launchScanner()
        }
    }

    fun onScanButtonClick() {
        val permissionGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (permissionGranted) {
            launchScanner()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Error Dialog with Gallery fallback option
    errorDialog?.let { msg ->
        AlertDialog(
            onDismissRequest = { errorDialog = null },
            title = { Text("Scanner Info") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(
                    onClick = {
                        errorDialog = null
                        galleryLauncher.launch("image/*")
                    }
                ) {
                    Text("Open Gallery")
                }
            },
            dismissButton = {
                TextButton(onClick = { errorDialog = null }) {
                    Text("OK")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.scan_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            DisclaimerBanner(modifier = Modifier.padding(bottom = 24.dp))

            if (state.isScanning) {
                LoadingStateView(message = state.progressMessage)
            } else {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(80.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = stringResource(R.string.scan_title),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Point your camera at a paper shopping bill to extract GST details and check for rate mismatches.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(32.dp))

                Button(
                    onClick = { onScanButtonClick() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                ) {
                    Icon(
                        Icons.Default.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scan Bill with Camera")
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = { galleryLauncher.launch("image/*") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                ) {
                    Icon(
                        Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose from Gallery")
                }

                state.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(16.dp))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}
