package com.fankrits.mateprint

import com.hp.jipp.model.Operation
import com.hp.jipp.model.Status
import com.hp.jipp.model.Types
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private fun ops(vararg o: Operation) = listOf(Types.operationsSupported.of(o.toList()))

class IppSendTest {
    private suspend fun send(
        fake: FakeIppPrinter,
        link: IppLink = IppLink(pollMs = 5, waitMs = 100),
        cfg: PrintJobConfig = PrintJobConfig(printerId = "t", color = false, dpi = 72),
    ): String {
        val probe = link.probe(fake.address)
        val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
        return link.print(printer, SampleDoc, cfg)
    }

    @Test
    fun `a printer that lists Create-Job and Send-Document gets the job in two steps`() = runBlocking {
        FakeIppPrinter(extra = ops(Operation.printJob, Operation.createJob, Operation.sendDocument, Operation.cancelJob)).use { fake ->
            send(fake)
            assertEquals(listOf(Operation.getPrinterAttributes, Operation.createJob, Operation.sendDocument), fake.seen.map { it.operation }.take(3))
            assertTrue(fake.body.isNotEmpty())
        }
    }

    @Test
    fun `cancelling the coroutine while the pages go out cancels the job on the printer`() = runBlocking {
        // The fake holds the Send-Document request open until released; cancel while it waits.
        FakeIppPrinter(extra = ops(Operation.createJob, Operation.sendDocument, Operation.cancelJob), hold = true).use { fake ->
            var caught: Throwable? = null
            val running = launch(Dispatchers.Default) {
                try {
                    send(fake)
                } catch (t: Throwable) {
                    caught = t
                    throw t
                }
            }
            fake.waitUntilHolding()
            running.cancelAndJoin()
            assertTrue(caught is CancellationException)
            assertEquals(Operation.cancelJob, fake.seen.last().operation)
        }
    }

    @Test
    fun `settings the printer refuses are reported before anything is sent`() = runBlocking {
        FakeIppPrinter(
            extra = ops(Operation.printJob, Operation.validateJob),
            reject = mapOf(Operation.validateJob to Status.clientErrorAttributesOrValuesNotSupported),
            unsupported = listOf(Types.sides.unsupported()),
        ).use { fake ->
            val e = assertFailsWith<IllegalStateException> { send(fake) }
            assertTrue("won't take these settings" in e.message!!)
            assertTrue("sides" in e.message!!)
            assertTrue(fake.seen.any { it.operation == Operation.validateJob })
            assertTrue(fake.seen.none { it.operation == Operation.printJob })
        }

        FakeIppPrinter(
            extra = ops(Operation.printJob, Operation.validateJob),
            reject = mapOf(Operation.validateJob to Status.clientErrorNotPossible),
        ).use { fake ->
            val e = assertFailsWith<IllegalStateException> { send(fake) }
            assertTrue("won't take these settings" in e.message!!)
            assertTrue(fake.seen.none { it.operation == Operation.printJob })
        }
    }

    @Test
    fun `a printer that lists Validate-Job checks settings before printing`() = runBlocking {
        FakeIppPrinter(extra = ops(Operation.printJob, Operation.validateJob)).use { fake ->
            send(fake)
            assertEquals(listOf(Operation.getPrinterAttributes, Operation.validateJob, Operation.printJob), fake.seen.map { it.operation }.take(3))
        }
    }
}
