package com.cscanner.app

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.cscanner.app.data.StorageRepository
import com.cscanner.app.ui.ScannerViewModel
import com.cscanner.app.ui.screen.CameraScreen
import com.cscanner.app.ui.screen.EditorScreen
import com.cscanner.app.ui.screen.HomeScreen
import com.cscanner.app.ui.screen.ReviewScreen
import com.cscanner.app.ui.theme.CScannerTheme
import com.cscanner.app.util.BitmapLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CScannerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    CScannerNavHost()
                }
            }
        }
    }
}

private object Routes {
    const val HOME = "home"
    const val CAMERA = "camera"
    const val REVIEW = "review"
    const val EDITOR = "editor"
}

@Composable
private fun CScannerNavHost() {
    val nav = rememberNavController()
    val vm: ScannerViewModel = viewModel()
    val context = LocalContext.current
    val state by vm.ui.collectAsState()
    val scope = rememberCoroutineScope()

    val repository = remember { StorageRepository(context) }
    // Only show the OCR dialog once text has actually come back.
    var ocrRequested by remember { mutableStateOf(false) }

    val ocrTextShown = if (ocrRequested && !state.busy) state.ocrText else null

    // Pick an image from the gallery (Photo Picker — no storage permission needed)
    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    BitmapLoader.loadUri(context, uri, 2600)
                }
                if (bmp == null) {
                    Toast.makeText(context, "Gagal memuat gambar", Toast.LENGTH_SHORT).show()
                } else {
                    vm.addImportedBitmap(bmp)
                    nav.navigate(Routes.REVIEW) { launchSingleTop = true }
                }
            }
        }
    }

    fun openPicker() {
        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    LaunchedEffect(Unit) { vm.refreshDocuments() }

    NavHost(navController = nav, startDestination = Routes.HOME) {

        composable(Routes.HOME) {
            LaunchedEffect(Unit) { vm.refreshDocuments() }
            HomeScreen(
                documents = state.documents,
                onScan = {
                    vm.startSession()
                    nav.navigate(Routes.CAMERA)
                },
                onImport = { openPicker() },
                onOpenDocument = { id ->
                    // Opening an existing doc: load its pages into the session for review.
                    scope.launch {
                        vm.clearSession()
                        val dir = repository.documentDir(id)
                        repository.pageFiles(dir).forEach { vm.addExistingPage(it) }
                        nav.navigate(Routes.REVIEW)
                    }
                },
                loadThumbnail = load@{ doc ->
                    val first = doc.pages.firstOrNull() ?: return@load null
                    runCatching {
                        val src = BitmapLoader.load(java.io.File(first.sourcePath), 600)
                        com.cscanner.app.imaging.ImageProcessor.downscale(src, 400)
                    }.getOrNull()
                },
            )
        }

        composable(Routes.CAMERA) {
            var pendingNavigate by remember { mutableStateOf(false) }

            CameraScreen(
                repository = repository,
                onCaptured = { file ->
                    pendingNavigate = true
                    vm.addCapturedFile(file)
                },
                onImport = { openPicker() },
                onBack = {
                    if (state.pages.isEmpty()) {
                        vm.finishSession()
                        nav.popBackStack()
                    } else {
                        nav.navigate(Routes.REVIEW) {
                            popUpTo(Routes.CAMERA) { inclusive = true }
                        }
                    }
                },
            )

            // Navigate to review only after the capture actually landed as a page,
            // and only if we are still on the camera screen (avoids double-push).
            LaunchedEffect(state.pages.size, pendingNavigate) {
                if (pendingNavigate && !state.busy && state.pages.isNotEmpty() &&
                    nav.currentDestination?.route == Routes.CAMERA
                ) {
                    pendingNavigate = false
                    nav.navigate(Routes.REVIEW) {
                        popUpTo(Routes.CAMERA) { inclusive = true }
                    }
                }
            }
        }

        composable(Routes.REVIEW) {
            ReviewScreen(
                pages = state.pages,
                busy = state.busy,
                ocrText = ocrTextShown,
                onBack = {
                    vm.finishSession()
                    nav.popBackStack(Routes.HOME, inclusive = false)
                },
                onEditPage = { index ->
                    vm.openEditor(index)
                    nav.navigate(Routes.EDITOR)
                },
                onAddPage = {
                    nav.navigate(Routes.CAMERA)
                },
                onExportPdf = {
                    vm.exportPdf { file ->
                        if (file == null) {
                            Toast.makeText(context, "Gagal membuat PDF", Toast.LENGTH_SHORT).show()
                        } else {
                            scope.launch {
                                val shared = vm.shareAsPdf(context, file)
                                if (shared == null) {
                                    Toast.makeText(context, "Gagal menyimpan PDF", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        "PDF tersimpan: ${shared.displayName}",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                    shareFile(context, shared.uri, "Bagikan PDF")
                                }
                            }
                        }
                    }
                },
                onShare = {
                    vm.exportPdf { file ->
                        if (file == null) {
                            Toast.makeText(context, "Gagal membuat PDF", Toast.LENGTH_SHORT).show()
                        } else {
                            scope.launch {
                                val shared = vm.shareAsPdf(context, file)
                                if (shared != null) {
                                    shareFile(context, shared.uri, "Bagikan PDF")
                                } else {
                                    Toast.makeText(context, "Gagal menyiapkan berkas", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                },
                onRunOcr = {
                    ocrRequested = true
                    vm.runOcr { }
                },
                onCopyOcr = { Toast.makeText(context, "Teks disalin", Toast.LENGTH_SHORT).show() },
                onDismissOcr = { ocrRequested = false },
            )
        }

        composable(Routes.EDITOR) {
            var showCrop by remember { mutableStateOf(true) }
            val page = state.editingIndex?.let { state.pages.getOrNull(it) }

            // Re-render preview whenever corners/filter/rotation change, after the source loads
            LaunchedEffect(page?.corners, page?.filter, page?.rotation, state.sourceBitmap) {
                if (state.sourceBitmap != null) vm.renderPreview()
            }

            EditorScreen(
                source = state.sourceBitmap,
                page = page,
                preview = state.previewBitmap,
                showCrop = showCrop,
                onCornersChange = { vm.updateCorners(it) },
                onFilterChange = { vm.setFilter(it) },
                onRotate = { vm.rotateCurrent() },
                onAutoDetect = { vm.autoDetectCorners() },
                onToggleMode = { showCrop = !showCrop },
                onDone = {
                    vm.closeEditor()
                    nav.popBackStack()
                },
                onBack = {
                    vm.closeEditor()
                    nav.popBackStack()
                },
            )
        }
    }
}

/** Fires a system share sheet for a single file. */
private fun shareFile(context: android.content.Context, uri: Uri, title: String) {
    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = context.contentResolver.getType(uri) ?: "application/pdf"
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(android.content.Intent.createChooser(share, title))
    }
}
