package com.hayahsc3.ilha

import android.app.PendingIntent
import android.graphics.drawable.Drawable
import android.media.session.MediaController
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

enum class Kind(val priority: Int) {
    CALL(100), ALERT(90), NAV(80), ONGOING(60), CHARGE(50), MEDIA(40)
}

/** Uma "atividade ao vivo" que a pílula pode mostrar. */
data class Live(
    val key: String,
    val kind: Kind,
    val title: String,
    val text: String,
    val icon: Drawable? = null,
    val art: Drawable? = null,
    val progress: Int = 0,
    val max: Int = 0,
    val indeterminate: Boolean = false,
    val intent: PendingIntent? = null,
    val controller: MediaController? = null,
    val playing: Boolean = false,
    /** 0 = fica até ser removida; senão, horário (ms) em que some sozinha. */
    val expires: Long = 0L,
    /** Se true, a pílula expande sozinha quando a atividade aparece. */
    val popup: Boolean = false
)

data class NotifLine(
    val app: String,
    val title: String,
    val text: String,
    val intent: PendingIntent?
)

/** Ponto de encontro entre o leitor de notificações e a pílula (mesmo processo). */
object Hub {
    private val main = Handler(Looper.getMainLooper())
    private val items = LinkedHashMap<String, Live>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private var popupKey: String? = null

    @Volatile
    var recent: List<NotifLine> = emptyList()

    fun addListener(l: () -> Unit) {
        listeners.add(l)
    }

    fun removeListener(l: () -> Unit) {
        listeners.remove(l)
    }

    private val prefListeners = CopyOnWriteArrayList<() -> Unit>()

    fun addPrefsListener(l: () -> Unit) {
        prefListeners.add(l)
    }

    fun removePrefsListener(l: () -> Unit) {
        prefListeners.remove(l)
    }

    fun changed() {
        main.post { listeners.forEach { it() } }
    }

    /** Chamado pela tela de ajustes quando uma configuração muda. */
    fun prefsChanged() {
        main.post {
            prefListeners.forEach { it() }
            listeners.forEach { it() }
        }
    }

    @Synchronized
    fun removeWithPrefix(prefix: String) {
        val it = items.keys.iterator()
        while (it.hasNext()) if (it.next().startsWith(prefix)) it.remove()
    }

    @Synchronized
    fun put(l: Live) {
        val isNew = !items.containsKey(l.key)
        items[l.key] = l
        if (l.popup && isNew) popupKey = l.key
        changed()
    }

    @Synchronized
    fun remove(key: String) {
        if (items.remove(key) != null) changed()
    }

    @Synchronized
    fun get(key: String?): Live? = if (key == null) null else items[key]

    @Synchronized
    fun keys(): Set<String> = items.keys.toSet()

    /** Remove (sem avisar) o que já expirou. */
    @Synchronized
    fun prune() {
        val now = System.currentTimeMillis()
        val it = items.entries.iterator()
        while (it.hasNext()) {
            val e = it.next().value
            if (e.expires in 1..now) it.remove()
        }
    }

    @Synchronized
    fun all(): List<Live> = items.values.sortedByDescending { it.kind.priority }

    @Synchronized
    fun takePopup(): String? {
        val k = popupKey
        popupKey = null
        return k
    }
}
