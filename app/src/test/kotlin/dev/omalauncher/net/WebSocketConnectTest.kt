package dev.omalauncher.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch

class WebSocketConnectTest {
    private val ipv4 = InetAddress.getByName("127.0.0.1")
    private val ipv6 = InetAddress.getByName("::1")

    @Test fun fallsBackQuickly() {
        val idle = IdleSocket()
        val live = Socket()
        ServerSocket(0, 1, ipv6).use { server ->
            val sockets = listOf(idle, live).iterator()
            val began = System.nanoTime()
            WebSocket.connectTcp(listOf(ipv4, ipv6), server.localPort, 15_000) { sockets.next() }.use {
                assertSame(live, it)
                assertEquals(ipv6, it.inetAddress)
                assertTrue(idle.isClosed)
                assertTrue(elapsedMillis(began) < 2_000)
            }
        }
    }

    @Test fun failsWithTheFirstError() {
        val first = IOException("first")
        val second = IOException("second")
        val error = runCatching {
            WebSocket.connectTcp(listOf(ipv4, ipv6), 9, 5_000) {
                object : Socket() {
                    override fun connect(endpoint: SocketAddress, timeout: Int) {
                        throw if ((endpoint as InetSocketAddress).address == ipv4) first else second
                    }
                }
            }
        }.exceptionOrNull()
        assertSame(first, error)
        assertEquals(listOf(second), first.suppressed.toList())
    }

    @Test fun timesOut() {
        val idle = IdleSocket()
        val began = System.nanoTime()
        val error = runCatching { WebSocket.connectTcp(listOf(ipv4), 9, 500) { idle } }.exceptionOrNull()
        assertTrue("$error", error is SocketTimeoutException)
        assertTrue(idle.isClosed)
        assertTrue(elapsedMillis(began) < 2_000)
    }

    private fun elapsedMillis(start: Long) = (System.nanoTime() - start) / 1_000_000

    private class IdleSocket : Socket() {
        private val closed = CountDownLatch(1)

        override fun connect(endpoint: SocketAddress, timeout: Int) {
            closed.await()
            throw SocketException("closed")
        }

        override fun close() {
            super.close()
            closed.countDown()
        }
    }
}
