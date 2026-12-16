package com.venomai.free.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class SalesBotLinksTest {

    @Test
    fun `falls back to official venom_zbot when RTDB support links are empty`() {
        val links = RemoteSupportLinks()
        assertEquals("https://t.me/venom_zbot", links.effectiveSalesBotUrl())
        assertEquals("https://t.me/venom_zbot?start=buy_pro", links.buildSalesBotDeepLink("PRO"))
        assertEquals("https://t.me/venom_zbot?start=buy_max", links.buildSalesBotDeepLink("max"))
    }

    @Test
    fun `uses RTDB salesBotUrl and normalizes @handle`() {
        val links = RemoteSupportLinks(salesBotUrl = "@custom_venom_bot")
        assertEquals("https://t.me/custom_venom_bot", links.effectiveSalesBotUrl())
        assertEquals("https://t.me/custom_venom_bot?start=buy_pro", links.buildSalesBotDeepLink("PRO"))
    }

    @Test
    fun `falls back to telegramUrl if it points to a bot`() {
        val links = RemoteSupportLinks(telegramUrl = "https://t.me/venom_zbot")
        assertEquals("https://t.me/venom_zbot", links.effectiveSalesBotUrl())
    }
}
