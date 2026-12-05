package com.qmgrjx.ledger.core.network

import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class QuoteParsersTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient()

    @Test
    fun parsesTencentStockPayload() {
        val provider = TencentCnStockQuoteProvider(client)
        assertEquals("sh600519", provider.normalizeSymbol("600519"))
        assertEquals("sz000858", provider.normalizeSymbol("000858"))
        assertEquals("sh510300", provider.normalizeSymbol("510300"))

        val fields = MutableList(35) { "0" }
        fields[1] = "贵州茅台"
        fields[3] = "1520.50"
        fields[32] = "1.25"
        val payload = """v_sh600519="${fields.joinToString("~")}";"""
        val map = provider.parseTencentPayload(payload)
        val quote = map["sh600519"]
        assertNotNull(quote)
        assertEquals("贵州茅台", quote!!.name)
        assertEquals("1520.5", quote.priceDecimal)
        assertEquals(1.25f, quote.changePercent!!, 0.001f)
    }

    @Test
    fun parsesEastMoneyFundJsonp() {
        val provider = EastMoneyFundQuoteProvider(client, json)
        val jsonp = """jsonpgz({"fundcode":"110011","name":"易方达优质精选混合","dwjz":"4.8210","gsz":"4.8560","gszzl":"0.73"});"""
        val quote = provider.parseFundJsonp(jsonp, "110011")
        assertNotNull(quote)
        assertEquals("易方达优质精选混合", quote!!.name)
        assertEquals("4.856", quote.priceDecimal)
        assertEquals(0.73f, quote.changePercent!!, 0.001f)
    }

    @Test
    fun parsesCoinGeckoJson() {
        val provider = CoinGeckoCryptoQuoteProvider(client, json)
        val raw = """{"bitcoin":{"usd":95123.5,"usd_24h_change":2.4}}"""
        val quote = provider.parseCoinGeckoJson(raw)["bitcoin"]
        assertNotNull(quote)
        assertEquals("95123.5", quote!!.priceDecimal)
        assertEquals("USD", quote.currencyCode)
    }

    @Test
    fun parsesFxRatesToCny() {
        val provider = OpenErApiFxProvider(client, json)
        val raw = """{"result":"success","base_code":"CNY","rates":{"CNY":1,"USD":0.13888889,"JPY":20.0}}"""
        val rates = provider.parseCnyBaseRatesJson(raw)
        val usd = rates.first { it.baseCurrency == "USD" }
        val jpy = rates.first { it.baseCurrency == "JPY" }
        assertEquals("7.2", usd.rateDecimal.take(3))
        assertEquals("0.05", jpy.rateDecimal)
    }
}
