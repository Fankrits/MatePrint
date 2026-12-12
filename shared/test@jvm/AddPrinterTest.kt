package com.fankrits.mateprint

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Adding a printer the way a person does: every way of typing the address, against a printer that really answers over HTTP. */
class AddPrinterTest {
    @Test
    fun `every spelling of one address is one address`() {
        val want = "192.168.1.20"
        for (s in listOf("192.168.1.20", " 192.168.1.20 ", "192.168.1.20:631", "ipp://192.168.1.20", "http://192.168.1.20:631/ipp/print", "IPP://192.168.1.20/ipp/print/")) {
            assertEquals(want, normalizeAddress(s), s)
        }
        assertEquals("printer.local", normalizeAddress("Printer.LOCAL"))
        assertEquals("192.168.1.20:8631/ipp/lp", normalizeAddress("http://192.168.1.20:8631/ipp/lp"))
        assertEquals("[fe80::1]", normalizeAddress("[fe80::1]:631"))
        assertEquals("[fe80::1]:8631", normalizeAddress("ipp://[FE80::1]:8631"))
        assertEquals("ipp://[fe80::1]:631/ipp/print", ippUri("[fe80::1]").toString())
        assertEquals("ipp://[fe80::1]:8631/ipp/print", ippUri(normalizeAddress("[fe80::1]:8631")).toString())
    }

    @Test
    fun `a typo is explained before anything is sent`() {
        fun msg(s: String) = assertFailsWith<IllegalArgumentException>(s) { normalizeAddress(s) }.message!!
        assertTrue("doesn't look like an address" in msg("not a host"))
        assertTrue("doesn't look like an address" in msg(""))
        assertTrue("doesn't look like an address" in msg("   "))
        assertTrue("doesn't look like an address" in msg("[::1"))
        assertTrue("doesn't look like an address" in msg("ftp://192.168.1.20"))
        assertTrue("doesn't look like an address" in msg("192.168.1.20/a b"))
        assertTrue("port" in msg("192.168.1.20:abc"))
        assertTrue("port" in msg("192.168.1.20:99999"))
        assertTrue("port" in msg("192.168.1.20:0"))
        assertTrue("port" in msg("192.168.1.20:"))
        assertTrue("ipps" in msg("ipps://192.168.1.20"))
        assertTrue("ipps" in msg("https://192.168.1.20/ipp/print"))
    }

    @Test
    fun `the same printer typed three ways is added once, and a found copy is not offered again`() = runBlocking {
        FakeIppPrinter().use { fake ->
            val link = IppLink()
            val vm = PrintViewModel(saved = null, link = link, system = null)
            vm.addPrinter(fake.address)
            vm.addPrinter("ipp://${fake.address}")
            vm.addPrinter("http://${fake.address}/ipp/print/")
            val mine = vm.printers.filter { !it.builtIn }
            assertEquals(listOf(fake.address), mine.map { it.id })
            assertEquals(fake.address, vm.config.printerId)

            val shown = PrintViewModel(saved = null, link = object : PrinterLink by link {
                override suspend fun discover() = listOf(Found("Fake LaserJet", fake.address), Found("Other", "192.168.1.99"))
            }, system = null).also { it.addPrinter("ipp://${fake.address}") }.discover()
            assertEquals(listOf("192.168.1.99"), shown.map { it.address })
        }
    }

    @Test
    fun `a printer saved by an older version under another spelling is replaced, not doubled`() = runBlocking {
        FakeIppPrinter().use { fake ->
            val old = Printer("ipp://${fake.address}", "Old name", Transport.Wifi, "ipp://${fake.address}", Protocol.Ipp, IppLink().probe(fake.address).caps, null)
            val vm = PrintViewModel(saved = Saved(printers = listOf(old)), link = IppLink(), system = null)
            assertEquals(1, vm.printers.count { !it.builtIn })
            vm.addPrinter(fake.address)
            assertEquals(listOf(fake.address), vm.printers.filter { !it.builtIn }.map { it.id })
        }
    }

    @Test
    fun `something that answers HTTP but is not the printer's address is not called switched off`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() } // every path: 404
        try {
            val e = assertFailsWith<IllegalStateException> { IppLink().probe("127.0.0.1:${server.address.port}") }
            assertTrue("HTTP 404" in e.message!!, e.message)
            assertFalse("Is the printer on" in e.message!!, e.message)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `a refused connection and an IPv6 address both say they could not reach it`() = runBlocking {
        val gone = assertFailsWith<IllegalStateException> { IppLink().probe("127.0.0.1:1") }
        assertTrue("Couldn't reach 127.0.0.1:1" in gone.message!!, gone.message)
        val v6 = assertFailsWith<IllegalStateException> { IppLink().probe("[::1]:1") } // parsed and tried, not rejected as a typo
        assertTrue("Couldn't reach [::1]:1" in v6.message!!, v6.message)
    }

    @Test
    fun `a printer that never answers can be given up on, and nothing is added`() = runBlocking {
        FakeIppPrinter().use { fake ->
            val real = IppLink()
            val slow = object : PrinterLink by real {
                override suspend fun probe(address: String) = real.probe(address).also { delay(60_000) }
            }
            val vm = PrintViewModel(saved = null, link = slow, system = null)
            val adding = async(start = CoroutineStart.UNDISPATCHED) { runCatching { vm.addPrinter(fake.address) } }
            while (fake.seen.isEmpty()) delay(10) // the real printer has been asked
            adding.cancel()
            adding.join()
            assertEquals(0, vm.printers.count { !it.builtIn })
            assertFalse(vm.busy)
        }
    }
}
