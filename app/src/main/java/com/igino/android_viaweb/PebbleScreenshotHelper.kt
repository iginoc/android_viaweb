package com.igino.android_viaweb

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object PebbleScreenshotHelper {
    private const val TAG = "PebbleScreenshot"
    private const val ENDPOINT_SCREENSHOT = 8000

    fun captureScreenshot(host: String = "127.0.0.1", port: Int = 9000): Bitmap? {
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        val request = Request.Builder()
            .url("ws://$host:$port/")
            .build()

        val latch = CountDownLatch(1)
        var capturedBitmap: Bitmap? = null
        
        var responseCode: Int? = null
        var version: Int? = null
        var width = 0
        var height = 0
        var expectedBytes = 0
        val imageBuffer = ByteArrayOutputStream()

        val webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "WebSocket connected, sending screenshot request")
                // WebSocketRelayToWatch (0x01) + len (0x0001) + endpoint 8000 (0x1F40) + cmd 0x00
                val reqBytes = byteArrayOf(0x01, 0x00, 0x01, 0x1F.toByte(), 0x40.toByte(), 0x00)
                webSocket.send(ByteString.of(*reqBytes))
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                val data = bytes.toByteArray()
                if (data.isEmpty()) return

                // WebSocketRelayFromWatch = 0x00
                if ((data[0].toInt() == 0x00) && (data.size >= 5)) {
                    val buffer = ByteBuffer.wrap(data, 1, data.size - 1).order(ByteOrder.BIG_ENDIAN)
                    val len = buffer.short.toInt() and 0xFFFF
                    val endpoint = buffer.short.toInt() and 0xFFFF
                    
                    Log.d(TAG, "Relay from watch: endpoint=$endpoint, len=$len")

                    if (endpoint == ENDPOINT_SCREENSHOT) {
                        val payloadBytes = ByteArray(data.size - 5)
                        System.arraycopy(data, 5, payloadBytes, 0, payloadBytes.size)

                        if (responseCode == null) {
                            // Header: response_code (1 byte), version (4 bytes), width (4 bytes), height (4 bytes)
                            if (payloadBytes.size >= 13) {
                                val pBuf = ByteBuffer.wrap(payloadBytes).order(ByteOrder.BIG_ENDIAN)
                                val code = pBuf.get().toInt() and 0xFF
                                responseCode = code
                                if (code != 0) {
                                    webSocket.close(1000, "Error code $code")
                                    latch.countDown()
                                    return
                                }
                                val v = pBuf.int
                                version = v
                                width = pBuf.int
                                height = pBuf.int
                                expectedBytes = if (v == 1) (width * height) / 8 else width * height
                                
                                val initialDataSize = payloadBytes.size - 13
                                if (initialDataSize > 0) {
                                    imageBuffer.write(payloadBytes, 13, initialDataSize)
                                }
                            }
                        } else {
                            imageBuffer.write(payloadBytes)
                        }

                        if (expectedBytes > 0 && imageBuffer.size() >= expectedBytes) {
                            val rawData = imageBuffer.toByteArray()
                            capturedBitmap = decodeImage(version ?: 2, width, height, rawData)
                            webSocket.close(1000, "Done")
                            latch.countDown()
                        }
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "WebSocket failure: ${t.message}")
                latch.countDown()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                latch.countDown()
            }
        })

        try {
            latch.await(10, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Log.e(TAG, "Timeout waiting for screenshot", e)
        } finally {
            webSocket.close(1000, "Cleanup")
        }

        return capturedBitmap
    }

    private fun decodeImage(version: Int, width: Int, height: Int, data: ByteArray): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        if (version == 1) {
            val rowBytes = width / 8
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val byteIndex = y * rowBytes + (x / 8)
                    if (byteIndex < data.size) {
                        val byteVal = data[byteIndex].toInt() and 0xFF
                        val bit = (byteVal ushr (x % 8)) and 1
                        bitmap.setPixel(x, y, if (bit == 1) Color.WHITE else Color.BLACK)
                    }
                }
            }
        } else {
            // Version 2: 8-bit color palette (2-bit per channel: R, G, B)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val index = y * width + x
                    if (index < data.size) {
                        val pixel = data[index].toInt() and 0xFF
                        val r = ((pixel ushr 4) and 0x03) * 85
                        val g = ((pixel ushr 2) and 0x03) * 85
                        val b = ((pixel ushr 0) and 0x03) * 85
                        bitmap.setPixel(x, y, Color.rgb(r, g, b))
                    }
                }
            }
        }
        return bitmap
    }
}
