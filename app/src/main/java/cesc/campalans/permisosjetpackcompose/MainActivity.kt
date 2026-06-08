package cesc.campalans.permisosjetpackcompose

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MainScreen()
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun MainScreen() {
    // Determinem el permís d'emmagatzematge adequat segons la versió de l'S.O.
    val storagePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_VIDEO
    } else {
        Manifest.permission.WRITE_EXTERNAL_STORAGE
    }

    // Estat dels múltiples permisos requerits
    val permissionsState = rememberMultiplePermissionsState(
        permissions = listOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            storagePermission
        )
    )

    // Uri del vídeo gravat
    var videoUri by remember { mutableStateOf<Uri?>(null) }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (permissionsState.allPermissionsGranted) {
            AppContent(
                videoUri = videoUri,
                onVideoRecorded = { uri -> videoUri = uri }
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(16.dp)
            ) {
                val textToShow = if (permissionsState.shouldShowRationale) {
                    "L'aplicació necessita accedir a la càmera, el micròfon i l'emmagatzematge per poder gravar i reproduir vídeos de manera correcta."
                } else {
                    "Per fer ús de la gravació de vídeo, concedeix els permisos necessaris."
                }

                Text(text = textToShow, modifier = Modifier.padding(bottom = 16.dp))

                Button(onClick = { permissionsState.launchMultiplePermissionRequest() }) {
                    Text("Concedir Permisos")
                }
            }
        }
    }
}

@Composable
fun AppContent(videoUri: Uri?, onVideoRecorded: (Uri) -> Unit) {
    val context = LocalContext.current

    // Guardem en un estat la URI del fitxer temporal on la càmera escriurà el vídeo
    var tempVideoUri by remember { mutableStateOf<Uri?>(null) }

    // Launcher oficial d'Android per gravar un vídeo i desar-lo en una URI concreta
    val recordVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        if (success) {
            // Si la gravació té èxit, passem la URI temporal (que ja conté el vídeo) al reproductor
            tempVideoUri?.let { onVideoRecorded(it) }
            Toast.makeText(context, "Vídeo gravat i desat", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "S'ha cancel·lat la gravació", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Text(text = "Permisos concedits correctament")

        Button(onClick = {
            // 1. Creem el fitxer buit al disc i obtenim la seva URI de proveïdor de fitxers (FileProvider)
            val fileUri = crearFitxerVideo(context)
            if (fileUri != null) {
                tempVideoUri = fileUri
                // 2. Lancem la càmera indicant-li on ha de desar el fitxer final
                recordVideoLauncher.launch(fileUri)
            } else {
                Toast.makeText(context, "Error al crear el fitxer de destí", Toast.LENGTH_SHORT).show()
            }
        }) {
            Text("Gravar Vídeo")
        }

        // Si tenim un vídeo disponible, el reproduïm. Si en gravem un de nou, s'actualitzarà sol.
        if (videoUri != null) {
            // Fem servir un key=videoUri per forçar que es reiniciï el reproductor si es grava un vídeo nou
            key(videoUri) {
                VideoPlayerWidget(videoUri = videoUri)
            }
        } else {
            Text(text = "No hi ha cap vídeo gravat encara.")
        }
    }
}

@Composable
fun VideoPlayerWidget(videoUri: Uri) {
    val context = LocalContext.current

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            val mediaItem = MediaItem.fromUri(videoUri)
            setMediaItem(mediaItem)
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            exoPlayer.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exoPlayer
                useController = true
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .padding(16.dp)
    )
}

/**
 * Funció auxiliar per crear un fitxer .mp4 buit a la memòria de l'App
 * i retornar la seva corresponent URI segura (FileProvider).
 */
fun crearFitxerVideo(context: Context): Uri? {
    val timeStamp: String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
    val videoFileName = "VIDEO_${timeStamp}_"

    // Desem el vídeo al directori de pel·lícules privat de l'aplicació per evitar problemes de permisos
    val storageDir: File? = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)

    return try {
        val file = File.createTempFile(
            videoFileName, /* prefix */
            ".mp4",        /* suffix */
            storageDir     /* directory */
        )
        // Convertim el fitxer en una URI utilitzant el FileProvider declarat al Manifest
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}