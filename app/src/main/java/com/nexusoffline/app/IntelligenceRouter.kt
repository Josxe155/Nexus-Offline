package com.nexusoffline.app

/** All routing decisions are internal; the chat never displays service or model names. */
object IntelligenceRouter {
    val onlineOrder = listOf(Provider.GEMINI, Provider.GROQ, Provider.OPENROUTER)

    fun plan(connected: Boolean, consent: Boolean, configured: Set<Provider>, localReady: Boolean): List<Provider> = buildList {
        if (connected && consent) addAll(onlineOrder.filter { it in configured })
        if (localReady) add(Provider.LOCAL)
    }

    fun ready(connected: Boolean, consent: Boolean, configured: Set<Provider>, localReady: Boolean) =
        plan(connected, consent, configured, localReady).isNotEmpty()
}
