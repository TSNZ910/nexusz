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
        DISCONNECTED, CONNECTING, CONNECTED, DISCONNECTING
    }

    private val client = Nearby.getConnectionsClient(ctx)
    private val endpoints: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val pendingConnections: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val lastConnectedPeers: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var myName = "nx"
    private val serviceId = "com.nexusz.mesh"
    private val strategy = Strategy.P2P_CLUSTER
    
    private val handler = Handler(Looper.getMainLooper())
    private var connectionState = ConnectionState.DISCONNECTED
    private var retryCount = 0
    private var heartbeatTimer: Runnable? = null
    private var retryTimer: Runnable? = null
    private val HEARTBEAT_INTERVAL = 15000L
    private val RETRY_BASE_DELAY = 2000L
    private val MAX_RETRY_DELAY = 30000L
    
    private val payloadCb = object : PayloadCallback() {
        override fun onPayloadReceived(id: String, p: Payload) {
            Log.d("MeshManager", "📥 Payload received from: $id")
            p.asBytes()?.let {
                val message = String(it, Charsets.UTF_8)
                onPacket(message)
            }
        }

        override fun onPayloadTransferUpdate(id: String, u: PayloadTransferUpdate) {}
    }

    private val connCb = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            Log.d("MeshManager", "🤝 Connection initiated with: $id")
            client.acceptConnection(id, payloadCb)
        }

        override fun onConnectionResult(id: String, r: ConnectionResolution) {
            Log.d("MeshManager", "🔗 Connection result for $id: ${r.status.statusCode}")
            pendingConnections.remove(id)
            
            if (r.status.isSuccess) {
                endpoints.add(id)
                lastConnectedPeers.add(id)
                connectionState = ConnectionState.CONNECTED
                retryCount = 0
                Log.d("MeshManager", "✅ Connected to: $id. Total: ${endpoints.size}")
                onConnectionStateChanged(connectionState)
                onPeer()
                startHeartbeat()
            } else {
                Log.d("MeshManager", "❌ Connection failed for: $id")
                scheduleRetry()
            }
        }

        override fun onDisconnected(id: String) {
            Log.d("MeshManager", "👋 Disconnected from: $id")
            endpoints.remove(id)
            pendingConnections.remove(id)
            
            // Notify JavaScript about disconnection
            onPeerDisconnected()
            
            if (endpoints.isEmpty()) {
                connectionState = ConnectionState.DISCONNECTED
                onConnectionStateChanged(connectionState)
                stopHeartbeat()
                scheduleRetry()
            }
        }
    }

    private val discCb = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
            Log.d("MeshManager", "🔍 Endpoint found: $id")
            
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
        Log.d("MeshManager", "🚀 Starting mesh with name: $name")
        stop()
        myName = name
        connectionState = ConnectionState.CONNECTING
        onConnectionStateChanged(connectionState)

        try {
            client.startAdvertising(myName, serviceId, connCb, AdvertisingOptions.Builder().setStrategy(strategy).build())
        } catch (e: Exception) {
            Log.e("MeshManager", "Advertising failed", e)
        }

        try {
            client.startDiscovery(serviceId, discCb, DiscoveryOptions.Builder().setStrategy(strategy).build())
        } catch (e: Exception) {
            Log.e("MeshManager", "Discovery failed", e)
        }

        // Refresh discovery every 30 seconds to fix Nearby bug
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (connectionState != ConnectionState.CONNECTED) {
                    Log.d("MeshManager", "🔄 Refreshing discovery...")
                    try {
                        client.stopDiscovery()
                        client.startDiscovery(serviceId, discCb, DiscoveryOptions.Builder().setStrategy(strategy).build())
                    } catch (e: Exception) {
                        Log.e("MeshManager", "Discovery refresh failed", e)
                    }
                }
                handler.postDelayed(this, 30000)
            }
        }, 30000)

        Log.d("MeshManager", "✅ Mesh started")
    }

    fun broadcast(json: String): Int {
        val list = endpoints.toList()
        Log.d("MeshManager", "📡 Broadcasting to ${list.size} endpoints")

        if (list.isEmpty()) {
            return 0
        }

        try {
            client.sendPayload(list, Payload.fromBytes(json.toByteArray(Charsets.UTF_8)))
            return list.size
        } catch (e: Exception) {
            Log.e("MeshManager", "Broadcast failed", e)
            return 0
        }
    }

    fun getEndpointCount(): Int {
        return endpoints.size
    }

    fun getConnectionState(): ConnectionState {
        return connectionState
    }

    private fun startHeartbeat() {
        stopHeartbeat()
        heartbeatTimer = object : Runnable {
            override fun run() {
                if (connectionState == ConnectionState.CONNECTED && endpoints.isNotEmpty()) {
                    val ping = """{"type":"heartbeat","ts":${System.currentTimeMillis()}}"""
                    broadcast(ping)
                    Log.d("MeshManager", "💓 Heartbeat sent")
                }
                handler.postDelayed(this, HEARTBEAT_INTERVAL)
            }
        }
        handler.post(heartbeatTimer!!)
    }

    private fun stopHeartbeat() {
        heartbeatTimer?.let { handler.removeCallbacks(it) }
        heartbeatTimer = null
    }

    private fun scheduleRetry() {
        retryTimer?.let { handler.removeCallbacks(it) }
        
        val delay = Math.min(RETRY_BASE_DELAY * (1 shl retryCount), MAX_RETRY_DELAY)
        retryCount++
        
        Log.d("MeshManager", "⏳ Scheduling retry in ${delay}ms (attempt $retryCount)")
        
        retryTimer = Runnable {
            if (connectionState == ConnectionState.DISCONNECTED) {
                Log.d("MeshManager", "🔄 Retrying connection...")
                try {
                    client.stopDiscovery()
                    client.startDiscovery(serviceId, discCb, DiscoveryOptions.Builder().setStrategy(strategy).build())
                } catch (e: Exception) {
                    Log.e("MeshManager", "Retry discovery failed", e)
                }
            }
        }
        handler.postDelayed(retryTimer!!, delay)
    }

    fun stop() {
        Log.d("MeshManager", "🛑 Stopping mesh")
        stopHeartbeat()
        retryTimer?.let { handler.removeCallbacks(it) }
        
        try { client.stopAdvertising() } catch (e: Exception) {}
        try { client.stopDiscovery() } catch (e: Exception) {}
        try { client.stopAllEndpoints() } catch (e: Exception) {}
        
        endpoints.clear()
        pendingConnections.clear()
        connectionState = ConnectionState.DISCONNECTED
    }
}
