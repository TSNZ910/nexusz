package com.nexusz.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import java.util.concurrent.ConcurrentHashMap

class MeshManager(
    ctx: Context,
    private val onPacket: (String) -> Unit,
    private val onPeer: () -> Unit,
    private val onPeerDisconnected: () -> Unit,
    private val onConnectionStateChanged: (ConnectionState) -> Unit
) {
    enum class ConnectionState {
        DISCONNECTED, CONNECTING, CONNECTED
    }

    private val client = Nearby.getConnectionsClient(ctx)
    private val endpoints: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val pendingConnections: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var myName = "nx"
    private val serviceId = "com.nexusz.mesh"
    
    // ✅ P2P_POINT_TO_POINT - best for 2 devices
    private val strategy = Strategy.P2P_POINT_TO_POINT
    private val strategyName = "P2P_POINT_TO_POINT"  // ✅ hardcoded string
    
    private val handler = Handler(Looper.getMainLooper())
    private var connectionState = ConnectionState.DISCONNECTED
    private var retryCount = 0
    private var discoveryRefreshRunnable: Runnable? = null
    private var retryRunnable: Runnable? = null
    
    private val payloadCb = object : PayloadCallback() {
        override fun onPayloadReceived(id: String, p: Payload) {
            Log.d("MeshManager", "📥 Payload from: $id")
            p.asBytes()?.let { 
                val msg = String(it, Charsets.UTF_8)
                Log.d("MeshManager", "📥 Message length: ${msg.length}")
                onPacket(msg) 
            }
        }
        override fun onPayloadTransferUpdate(id: String, u: PayloadTransferUpdate) {}
    }

    private val connCb = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            Log.d("MeshManager", "🤝 Connection initiated: $id (${info.endpointName})")
            client.acceptConnection(id, payloadCb)
        }

        override fun onConnectionResult(id: String, r: ConnectionResolution) {
            Log.d("MeshManager", "🔗 Result for $id: ${r.status.statusCode}")
            pendingConnections.remove(id)
            
            if (r.status.isSuccess) {
                endpoints.add(id)
                connectionState = ConnectionState.CONNECTED
                retryCount = 0
                Log.d("MeshManager", "✅ CONNECTED! Total endpoints: ${endpoints.size}")
                onConnectionStateChanged(connectionState)
                onPeer()
            } else {
                Log.d("MeshManager", "❌ Connection failed for $id")
                if (endpoints.isEmpty()) {
                    connectionState = ConnectionState.DISCONNECTED
                    onConnectionStateChanged(connectionState)
                }
                scheduleRetry()
            }
        }

        override fun onDisconnected(id: String) {
            Log.d("MeshManager", "👋 Disconnected: $id")
            endpoints.remove(id)
            pendingConnections.remove(id)
            onPeerDisconnected()
            
            if (endpoints.isEmpty()) {
                connectionState = ConnectionState.DISCONNECTED
                onConnectionStateChanged(connectionState)
                scheduleRetry()
            }
        }
    }

    private val discCb = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
            Log.d("MeshManager", "🔍 Endpoint found: $id (${info.endpointName})")
            if (!endpoints.contains(id) && !pendingConnections.contains(id)) {
                pendingConnections.add(id)
                Log.d("MeshManager", "📤 Requesting connection to: $id")
                client.requestConnection(myName, id, connCb)
            }
        }

        override fun onEndpointLost(id: String) {
            Log.d("MeshManager", "❌ Endpoint lost: $id")
            pendingConnections.remove(id)
        }
    }

    fun start(name: String) {
        Log.d("MeshManager", "🚀 Starting mesh: $name with strategy: $strategyName")
        stop()
        myName = name
        connectionState = ConnectionState.CONNECTING
        onConnectionStateChanged(connectionState)

        try {
            client.startAdvertising(
                myName, serviceId, connCb,
                AdvertisingOptions.Builder().setStrategy(strategy).build()
            )
            Log.d("MeshManager", "✅ Advertising started")
        } catch (e: Exception) {
            Log.e("MeshManager", "❌ Advertising failed", e)
        }

        try {
            client.startDiscovery(
                serviceId, discCb,
                DiscoveryOptions.Builder().setStrategy(strategy).build()
            )
            Log.d("MeshManager", "✅ Discovery started")
        } catch (e: Exception) {
            Log.e("MeshManager", "❌ Discovery failed", e)
        }

        // ✅ Discovery refresh every 5 seconds
        discoveryRefreshRunnable = object : Runnable {
            override fun run() {
                if (connectionState != ConnectionState.CONNECTED) {
                    Log.d("MeshManager", "🔄 Refreshing discovery...")
                    try {
                        client.stopDiscovery()
                        client.startDiscovery(
                            serviceId, discCb,
                            DiscoveryOptions.Builder().setStrategy(strategy).build()
                        )
                    } catch (e: Exception) {
                        Log.e("MeshManager", "❌ Discovery refresh failed", e)
                    }
                }
                handler.postDelayed(this, 5000)
            }
        }
        handler.postDelayed(discoveryRefreshRunnable!!, 5000)
    }

    fun broadcast(json: String): Int {
        val list = endpoints.toList()
        if (list.isEmpty()) return 0
        try {
            client.sendPayload(list, Payload.fromBytes(json.toByteArray(Charsets.UTF_8)))
            Log.d("MeshManager", "📡 Broadcast to ${list.size} devices")
            return list.size
        } catch (e: Exception) {
            Log.e("MeshManager", "❌ Broadcast failed", e)
            return 0
        }
    }

    fun getEndpointCount(): Int = endpoints.size
    fun getConnectionState(): ConnectionState = connectionState
    
    fun getDebugInfo(): String {
        // ✅ FIXED: strategy.name ki jagah strategyName use kiya
        return """
            State: ${connectionState.name}
            Strategy: $strategyName
            Endpoints: ${endpoints.size}
            Pending: ${pendingConnections.size}
            Retry: $retryCount
        """.trimIndent()
    }

    private fun scheduleRetry() {
        retryRunnable?.let { handler.removeCallbacks(it) }
        retryCount++
        val delay = Math.min(2000L * retryCount, 10000L)
        Log.d("MeshManager", "⏳ Retry in ${delay}ms (attempt $retryCount)")
        
        retryRunnable = Runnable {
            if (connectionState == ConnectionState.DISCONNECTED) {
                Log.d("MeshManager", "🔄 Retrying discovery...")
                connectionState = ConnectionState.CONNECTING
                onConnectionStateChanged(connectionState)
                try {
                    client.stopDiscovery()
                    client.startDiscovery(
                        serviceId, discCb,
                        DiscoveryOptions.Builder().setStrategy(strategy).build()
                    )
                } catch (e: Exception) {
                    Log.e("MeshManager", "❌ Retry failed", e)
                }
            }
        }
        handler.postDelayed(retryRunnable!!, delay)
    }

    fun stop() {
        Log.d("MeshManager", "🛑 Stopping mesh")
        discoveryRefreshRunnable?.let { handler.removeCallbacks(it) }
        retryRunnable?.let { handler.removeCallbacks(it) }
        try { client.stopAdvertising() } catch (e: Exception) {}
        try { client.stopDiscovery() } catch (e: Exception) {}
        try { client.stopAllEndpoints() } catch (e: Exception) {}
        endpoints.clear()
        pendingConnections.clear()
        connectionState = ConnectionState.DISCONNECTED
    }
}
