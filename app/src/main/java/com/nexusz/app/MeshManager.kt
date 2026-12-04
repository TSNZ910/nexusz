package com.nexusz.app

import android.content.Context
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import java.util.concurrent.ConcurrentHashMap

/** Offline mesh: Bluetooth / Wi-Fi Direct ke through nearby phones se connect (Google Nearby Connections). */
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
            p.asBytes()?.let { onPacket(String(it, Charsets.UTF_8)) }
        }
        override fun onPayloadTransferUpdate(id: String, u: PayloadTransferUpdate) {}
    }

    private val connCb = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            client.acceptConnection(id, payloadCb)
        }
        override fun onConnectionResult(id: String, r: ConnectionResolution) {
            if (r.status.isSuccess) { endpoints.add(id); onPeer() }
        }
        override fun onDisconnected(id: String) { endpoints.remove(id) }
    }

    private val discCb = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
            // Dono taraf se ek saath request na jaye: sirf chhota naam request kare
            if (!endpoints.contains(id) && myName < info.endpointName) {
                client.requestConnection(myName, id, connCb)
            }
        }
        override fun onEndpointLost(id: String) {}
    }

    fun start(name: String) {
        stop()
        myName = name
        client.startAdvertising(myName, serviceId, connCb, AdvertisingOptions.Builder().setStrategy(strategy).build())
        client.startDiscovery(serviceId, discCb, DiscoveryOptions.Builder().setStrategy(strategy).build())
    }

    fun broadcast(json: String): Int {
        val list = endpoints.toList()
        if (list.isEmpty()) return 0
        client.sendPayload(list, Payload.fromBytes(json.toByteArray(Charsets.UTF_8)))
        return list.size
    }

    fun stop() {
        client.stopAdvertising(); client.stopDiscovery(); client.stopAllEndpoints(); endpoints.clear()
    }
}
