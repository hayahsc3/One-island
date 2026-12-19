package com.hayahsc3.ilha

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/** Tela de ajustes do Ilha. */
class MainActivity : Activity() {

    private lateinit var statusA11y: TextView
    private lateinit var statusListener: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }
        val scroll = ScrollView(this).apply {
            addView(column)
            setOnApplyWindowInsetsListener { v, insets ->
                val b = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(b.left, b.top, b.right, b.bottom)
                insets
            }
        }
        setContentView(scroll)

        column.addView(text("Ilha", 30f, Color.WHITE, true))
        column.addView(text("Pílula flutuante no topo da tela para música, ligações, corridas e notificações.", 14f, 0xFFB0B0B0.toInt()))

        // ---- permissões
        column.addView(section("1. Permissões"))
        statusA11y = text("", 14f, Color.WHITE)
        column.addView(statusA11y)
        column.addView(button("Ativar acessibilidade (desenha a pílula)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        statusListener = text("", 14f, Color.WHITE)
        column.addView(statusListener)
        column.addView(button("Ativar acesso às notificações") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        column.addView(text(
            "Se o Android bloquear a opção (\"configuração restrita\"), abra as informações do app, " +
                    "toque nos três pontinhos e escolha \"Permitir configurações restritas\".",
            12f, 0xFF8E8E93.toInt()
        ))
        column.addView(button("Abrir informações do app") {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        })

        // ---- comportamento
        column.addView(section("2. Comportamento"))
        column.addView(switchRow("Esconder a pílula quando não houver atividade", Prefs.HIDE_IDLE, true))
        column.addView(switchRow("Tocar na câmera mostra hora, bateria e notificações", Prefs.HOTSPOT, true))

        column.addView(section("3. O que aparece na pílula"))
        column.addView(switchRow("Música e mídia", Prefs.SHOW_MEDIA, true))
        column.addView(switchRow("Ligações", Prefs.SHOW_CALLS, true))
        column.addView(switchRow("Atividades em andamento (Uber, iFood, navegação, downloads)", Prefs.SHOW_ONGOING, true))
        column.addView(switchRow("Notificações novas (aparecem por 5 s)", Prefs.SHOW_NOTIFS, true))
        column.addView(switchRow("Carregador conectado", Prefs.SHOW_CHARGING, true))

        // ---- posição
        column.addView(section("4. Posição e tamanho"))
        column.addView(text("Use o botão de teste e ajuste até a pílula cobrir a câmera frontal.", 12f, 0xFF8E8E93.toInt()))
        column.addView(slider("Distância do topo", Prefs.OFFSET, -10, 30, 0))
        column.addView(slider("Largura", Prefs.WIDTH, 120, 280, 180))
        column.addView(slider("Altura", Prefs.HEIGHT, 26, 48, 32))
        column.addView(button("Testar pílula") {
            Hub.put(
                Live(
                    key = "test", kind = Kind.ALERT, title = "Ilha funcionando",
                    text = "Pílula de teste", icon = packageManager.getApplicationIcon(packageName),
                    art = packageManager.getApplicationIcon(packageName),
                    expires = System.currentTimeMillis() + 6_000L, popup = true
                )
            )
        })

        // ---- apps
        column.addView(section("5. Apps"))
        column.addView(text(
            "Apps que viram atividade ao vivo enquanto tiverem notificação (pacotes separados por vírgula):",
            13f, Color.WHITE
        ))
        column.addView(edit(Prefs.LIVE_PACKAGES, Prefs.defaultLive()))
        column.addView(text("Apps ignorados (nunca aparecem na pílula):", 13f, Color.WHITE))
        column.addView(edit(Prefs.IGNORE_PACKAGES, ""))
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val a11y = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val a11yOn = a11y?.contains("$packageName/") == true && a11y.contains("IslandAccessibilityService")
        val lst = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        val lstOn = lst?.contains(packageName) == true
        statusA11y.text = if (a11yOn) "✅ Acessibilidade ativa" else "⚠️ Acessibilidade desligada"
        statusListener.text = if (lstOn) "✅ Acesso às notificações ativo" else "⚠️ Acesso às notificações desligado"
    }

    // ------------------------------------------------------------ helpers de UI

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun section(s: String) = text(s, 18f, 0xFF0A84FF.toInt(), true).apply {
        setPadding(0, dp(24), 0, dp(6))
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun switchRow(label: String, key: String, def: Boolean) = Switch(this).apply {
        text = label
        textSize = 15f
        setTextColor(Color.WHITE)
        setPadding(0, dp(8), 0, dp(8))
        isChecked = Prefs.bool(this@MainActivity, key, def)
        setOnCheckedChangeListener { _, v ->
            Prefs.setBool(this@MainActivity, key, v)
            Hub.prefsChanged()
        }
    }

    private fun slider(label: String, key: String, min: Int, max: Int, def: Int): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cur = Prefs.int(this, key, def)
        val title = text("$label: $cur dp", 14f, Color.WHITE)
        val bar = SeekBar(this).apply {
            this.max = max - min
            progress = cur - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    val v = p + min
                    title.text = "$label: $v dp"
                    if (fromUser) {
                        Prefs.setInt(this@MainActivity, key, v)
                        Hub.prefsChanged()
                    }
                }

                override fun onStartTrackingTouch(s: SeekBar) {
                    // mostra a pílula enquanto ajusta
                    Hub.put(
                        Live(
                            key = "test", kind = Kind.ALERT, title = "Ajustando…", text = "",
                            icon = packageManager.getApplicationIcon(packageName),
                            expires = System.currentTimeMillis() + 8_000L, popup = false
                        )
                    )
                }

                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        box.addView(title)
        box.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return box
    }

    private fun edit(key: String, def: String) = EditText(this).apply {
        setText(Prefs.str(this@MainActivity, key, def))
        setTextColor(Color.WHITE)
        textSize = 13f
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        gravity = Gravity.TOP
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                Prefs.setStr(this@MainActivity, key, s?.toString().orEmpty())
                Hub.prefsChanged()
            }
        })
    }
}
