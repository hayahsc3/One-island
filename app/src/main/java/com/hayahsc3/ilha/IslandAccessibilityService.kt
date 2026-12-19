package com.hayahsc3.ilha

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Serviço usado só para ter uma janela de sobreposição acima da barra de status
 * (TYPE_ACCESSIBILITY_OVERLAY). Não lê nada da tela.
 */
class IslandAccessibilityService : AccessibilityService() {
    private var controller: IslandController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        controller?.detach()
        controller = IslandController(this).also { it.attach() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        controller?.detach()
        controller = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        controller?.detach()
        controller = null
        super.onDestroy()
    }
}
