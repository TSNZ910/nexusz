package com.nexusz.app

import android.content.Context
import android.util.Log
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import java.util.concurrent.ConcurrentHashMap

class MeshManager(
    ctx: Context,
    private val onPacket: (String) -> Unit,
    private val onPeer: () -> Unit
) {
    private val client = Nearby.getConnectionsClient(ctx)
    private val endpoints: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val pendingConnections: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var myName = "nx"
    private val serviceId = "com.nexusz.mesh"
    private val strategy = Strategy.P2P_CLUSTER

    private val payloadCb = object : PayloadCallback() {
        override fun onPayloadReceived(id: String, p: Payload) {
            Log.d("MeshManager", "📥 Payload received from: $id")
            p.asBytes()?.let {
                val message = String(it, Charsets.UTF_8)
                Log.d("MeshManager", "📥 Message length: ${message.length}")
                onPacket(message)
            }
        }

        override fun onPayloadTransferUpdate(id: String, u: PayloadTransferUpdate) {
            // Transfer updates handled silently
        }
    }

    private val connCb = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            Log.d("MeshManager", "🤝 Connection initiated with: $id (${info.endpointName})")
            // Always accept incoming connection requests
            client.acceptConnection(id, payloadCb)
        }

        override fun onConnectionResult(id: String, r: ConnectionResolution) {
            Log.d("MeshManager", "🔗 Connection result for $id: ${r.status.statusCode}")
            pendingConnections.remove(id)
            
            if (r.status.isSuccess) {
                endpoints.add(id)
                Log.d("MeshManager", "✅ Successfully connected to: $id")
                onPeer()
            } else {
                Log.d("MeshManager", "❌ Connection failed for: $id")
            }
        }

        override fun onDisconnected(id: String) {
            Log.d("MeshManager", "👋 Disconnected from: $id")
            endpoints.remove(id)
            pendingConnections.remove(id)
        }
    }

    private val discCb = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
            Log.d("MeshManager", "🔍 Endpoint found: $id (${info.endpointName})")
            
            // FIX: Connect to ANY discovered endpoint (removed the myName < info.endpointName check)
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
        stop() // Ensure clean state before starting
        myName = name

        try {
            Log.d("MeshManager", "📢 Starting advertising")
            client.startAdvertising(
                myName,
                serviceId,
                connCb,
                AdvertisingOptions.Builder().setStrategy(strategy).build()
            )
        } catch (e: Exception) {
            Log.e("MeshManager", "Advertising failed", e)
        }

        try {
            Log.d("MeshManager", "🔍 Starting discovery")
            client.startDiscovery(
                serviceId,
                discCb,
                DiscoveryOptions.Builder().setStrategy(strategy).build()
            )
        } catch (e: Exception) {
            Log.e("MeshManager", "Discovery failed", e)
        }

        Log.d("MeshManager", "✅ Mesh started - Advertising and Discovering")
    }

    fun broadcast(json: String): Int {
        val list = endpoints.toList()
        Log.d("MeshManager", "📡 Broadcasting to ${list.size} endpoints")

        if (list.isEmpty()) {
            Log.d("MeshManager", "⚠️ No endpoints to broadcast to")
            return 0
        }

        try {
            client.sendPayload(list, Payload.fromBytes(json.toByteArray(Charsets.UTF_8)))
            Log.d("MeshManager", "✅ Broadcast sent to ${list.size} devices")
            return list.size
        } catch (e: Exception) {
            Log.e("MeshManager", "Broadcast failed", e)
            return 0
        }
    }

    fun stop() {
        Log.d("MeshManager", "🛑 Stopping mesh")
        try { client.stopAdvertising() } catch (e: Exception) {}
        try { client.stopDiscovery() } catch (e: Exception) {}
        try { client.stopAllEndpoints() } catch (e: Exception) {}
        endpoints.clear()
        pendingConnections.clear()
        Log.d("MeshManager", "✅ Mesh stopped")
    }
}
