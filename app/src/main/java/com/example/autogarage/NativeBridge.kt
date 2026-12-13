package com.example.autogarage

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File
import kotlin.concurrent.thread

/** Funzioni Android messe a disposizione della pagina (window.AutoGarageNative). */
class NativeBridge(private val activity: MainActivity) {

    /** Colore delle icone nelle barre di sistema, in base al tema scelto nell'app. */
    @JavascriptInterface
    fun setBars(dark: Boolean) {
        activity.runOnUiThread {
            val w = activity.window
            WindowInsetsControllerCompat(w, w.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    @JavascriptInterface
    fun syncReminders(json: String) {
        Reminders.sync(activity.applicationContext, json)
    }

    /** Dati per i widget della schermata Home (auto e scadenze non completate). */
    @JavascriptInterface
    fun syncWidgets(json: String) {
        WidgetData.save(activity.applicationContext, json)
    }

    /** Salva un file (backup, calendario) nella cartella Download. */
    @JavascriptInterface
    fun saveFile(name: String, mime: String, base64: String) {
        thread {
            try {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName(name, mime))
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val resolver = activity.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("insert")
                resolver.openOutputStream(uri)!!.use { it.write(bytes) }
                toast("Salvato in Download: ${safeName(name, mime)}")
            } catch (e: Exception) {
                toast("Salvataggio non riuscito")
            }
        }
    }

    /** Apre un file dell'Archivio (PDF o immagine) con l'app di sistema adatta. */
    @JavascriptInterface
    fun viewFile(name: String, mime: String, base64: String) {
        thread {
            try {
                val dir = File(activity.cacheDir, "shared").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val file = File(dir, safeName(name, mime))
                file.writeBytes(Base64.decode(base64, Base64.DEFAULT))
                val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)
                val intent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                activity.runOnUiThread {
                    try {
                        activity.startActivity(intent)
                    } catch (e: ActivityNotFoundException) {
                        Toast.makeText(activity, "Nessuna app per aprire questo file", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                toast("Impossibile aprire il file")
            }
        }
    }

    private fun toast(msg: String) =
        activity.runOnUiThread { Toast.makeText(activity, msg, Toast.LENGTH_LONG).show() }

    private fun safeName(name: String, mime: String): String {
        var n = name.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").ifBlank { "file" }
        if (!n.contains('.')) {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { n += ".$it" }
        }
        return n
    }
}
