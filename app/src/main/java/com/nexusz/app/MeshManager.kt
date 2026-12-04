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
    private var myName = "nx"
    private val serviceId = "com.nexusz.mesh"
    private val strategy = Strategy.P2P_CLUSTER

    private val payloadCb = object : PayloadCallback() {
        override fun onPayloadReceived(id: String, p: Payload) {
            Log.d("MeshManager", "📥 Payload received from: $id")
            p.asBytes()?.let { 
                val message = String(it, Charsets.UTF_8)
                Log.d("MeshManager", "📥 Message: $message")
                onPacket(message) 
            }
        }

        override fun onPayloadTransferUpdate(id: String, u: PayloadTransferUpdate) {
            Log.d("MeshManager", "📊 Transfer update: ${u.status}")
        }
    }

    private val connCb = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            Log.d("MeshManager", "🤝 Connection initiated with: $id (${info.endpointName})")
            client.acceptConnection(id, payloadCb)
        }

        override fun onConnectionResult(id: String, r: ConnectionResolution) {
            Log.d("MeshManager", "🔗 Connection result: ${r.status.statusCode}")
            if (r.status.isSuccess) { 
                endpoints.add(id)
                Log.d("MeshManager", "✅ Connected to: $id")
                onPeer() 
            } else {
                Log.d("MeshManager", "❌ Connection failed: $id")
            }
        }

        override fun onDisconnected(id: String) {
            Log.d("MeshManager", "👋 Disconnected from: $id")
            endpoints.remove(id)
        }
    }

    private val discCb = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
            Log.d("MeshManager", "🔍 Endpoint found: $id (${info.endpointName})")
            // Dono taraf se ek saath request na jaye: sirf chhota naam request kare
            if (!endpoints.contains(id) && myName < info.endpointName) {
                Log.d("MeshManager", "📤 Requesting connection to: $id")
                client.requestConnection(myName, id, connCb)
            } else {
                Log.d("MeshManager", "⏭️ Skipping: $id")
            }
        }

        override fun onEndpointLost(id: String) {
            Log.d("MeshManager", "❌ Endpoint lost: $id")
        }
    }

    fun start(name: String) {
        Log.d("MeshManager", "🚀 Starting mesh with name: $name")
        stop()
        myName = name
        
        Log.d("MeshManager", "📢 Starting advertising")
        client.startAdvertising(
            myName, 
            serviceId, 
            connCb, 
            AdvertisingOptions.Builder().setStrategy(strategy).build()
        )
        
        Log.d("MeshManager", "🔍 Starting discovery")
        client.startDiscovery(
            serviceId, 
            discCb, 
            DiscoveryOptions.Builder().setStrategy(strategy).build()
        )
        
        Log.d("MeshManager", "✅ Mesh started - Advertising and Discovering")
    }

    fun broadcast(json: String): Int {
        val list = endpoints.toList()
        Log.d("MeshManager", "📡 Broadcasting to ${list.size} endpoints")
        
        if (list.isEmpty()) {
            Log.d("MeshManager", "⚠️ No endpoints to broadcast to")
            return 0
        }
        
        client.sendPayload(
            list, 
            Payload.fromBytes(json.toByteArray(Charsets.UTF_8))
        )
        
        Log.d("MeshManager", "✅ Broadcast sent to ${list.size} devices")
        return list.size
    }

    fun stop() {
        Log.d("MeshManager", "🛑 Stopping mesh")
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        endpoints.clear()
        Log.d("MeshManager", "✅ Mesh stopped")
    }
}
