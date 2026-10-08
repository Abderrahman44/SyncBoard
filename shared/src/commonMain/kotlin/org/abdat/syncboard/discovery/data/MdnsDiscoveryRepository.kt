package org.abdat.syncboard.discovery.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.discovery.application.DiscoveryRepository
import org.abdat.syncboard.discovery.application.MdnsBrowseListener
import org.abdat.syncboard.discovery.application.MdnsFailure
import org.abdat.syncboard.discovery.application.MdnsPlatform
import org.abdat.syncboard.discovery.application.ResolvedService
import org.abdat.syncboard.discovery.domain.DiscoveryBlock
import org.abdat.syncboard.discovery.domain.NearbySession
import org.abdat.syncboard.discovery.domain.NearbySessions
import org.abdat.syncboard.discovery.domain.ServiceRecord
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.SessionDirectory
import org.abdat.syncboard.session.data.HostProbe
import org.abdat.syncboard.session.domain.Session

/**
 * Nearby sessions over mDNS (session-discovery spec, design D4). The platform only reports what
 * it hears; this class decides what is listed. A session is shown after its `/health` answers
 * with the advertised session id, probed every [probeIntervalMillis], shown as not responding
 * after a failed probe, and removed [removeAfterMillis] after its last good probe, or at once
 * when the platform reports it lost. Browsing runs only while [nearbySessions] is collected
 * (and [stopTimeoutMillis] after, so a screen rotation does not restart it).
 */
class MdnsDiscoveryRepository(
    private val platform: MdnsPlatform,
    private val probe: HostProbe,
    scope: CoroutineScope,
    private val now: () -> Long,
    private val probeIntervalMillis: Long = 3_000,
    private val probeTimeoutMillis: Long = 1_000,
    private val removeAfterMillis: Long = 10_000,
    private val tickMillis: Long = 1_000,
    private val lookupTimeoutMillis: Long = 3_000,
    stopTimeoutMillis: Long = 5_000,
    private val log: (String) -> Unit = {},
) : DiscoveryRepository, SessionDirectory {

    private sealed interface Event {
        data class Found(val service: ResolvedService) : Event
        data class Lost(val instance: String) : Event
        data class Failed(val failure: MdnsFailure) : Event
        data class Probed(val sid: String, val answeredBy: String?, val participants: Int) : Event
        data object Tick : Event
    }

    private class Entry(
        val record: ServiceRecord,
        var port: Int,
        var hosts: List<String>,
        val instances: MutableSet<String>,
        /** The host that last answered `/health`; it is always tried and shown first. */
        var goodHost: String? = null,
        var listed: Boolean = false,
        var reachable: Boolean = true,
        var lastGoodProbe: Long? = null,
        val firstSeen: Long,
        var participants: Int = 0,
        var probing: Boolean = false,
        var nextProbeAt: Long = 0,
    )

    private val shared: SharedFlow<NearbySessions> = channelFlow {
        val events = Channel<Event>(Channel.UNLIMITED)
        val table = linkedMapOf<String, Entry>()
        var blocked: DiscoveryBlock? = null

        val handle = platform.browse(ServiceRecord.SERVICE_TYPE, object : MdnsBrowseListener {
            override fun onFound(service: ResolvedService) { events.trySend(Event.Found(service)) }
            override fun onLost(instance: String) { events.trySend(Event.Lost(instance)) }
            override fun onFailure(failure: MdnsFailure) { events.trySend(Event.Failed(failure)) }
        })
        launch {
            while (true) {
                delay(tickMillis)
                events.send(Event.Tick)
            }
        }

        fun snapshot() = NearbySessions(
            networkName = null,
            isScanning = blocked == null,
            sessions = if (blocked != null) emptyList() else table.values.filter { it.listed }.map(::toNearby),
            blocked = blocked,
        )

        fun startProbe(sid: String, entry: Entry) {
            entry.probing = true
            entry.nextProbeAt = now() + probeIntervalMillis
            val candidates = entry.ordered().mapNotNull { HostAddress.parse("$it:${entry.port}") }
            launch {
                var answeredBy: String? = null
                var participants = 0
                for (address in candidates) {
                    val health = probe.probe(address, probeTimeoutMillis).getOrNull() ?: continue
                    if (health.sessionId != sid) break
                    answeredBy = address.host
                    participants = health.participants
                    break
                }
                events.send(Event.Probed(sid, answeredBy, participants))
            }
        }

        send(snapshot())
        try {
            for (event in events) {
                when (event) {
                    is Event.Found -> {
                        val record = ServiceRecord.decode(event.service.txt)
                        if (record == null) {
                            log("MdnsRecordInvalid")
                            continue
                        }
                        blocked = null
                        val hosts = event.service.hosts.filter { HostAddress.parse("$it:${event.service.port}") != null }
                        val entry = table[record.sessionId]
                        if (entry == null) {
                            val created = Entry(record, event.service.port, hosts, mutableSetOf(event.service.instance), firstSeen = now())
                            table[record.sessionId] = created
                            startProbe(record.sessionId, created)
                        } else {
                            entry.instances += event.service.instance
                            entry.port = event.service.port
                            // The latest report first: it is the most likely to be current.
                            entry.hosts = (hosts + entry.hosts).distinct()
                        }
                    }
                    is Event.Lost -> {
                        val gone = table.entries.filter { (_, entry) -> entry.instances.remove(event.instance) && entry.instances.isEmpty() }
                        gone.forEach { table.remove(it.key) }
                    }
                    is Event.Failed -> {
                        log("MdnsBrowseFailed(${event.failure})")
                        blocked = when (event.failure) {
                            MdnsFailure.PermissionDenied -> DiscoveryBlock.PermissionDenied
                            MdnsFailure.Unavailable, MdnsFailure.Other -> DiscoveryBlock.Unavailable
                        }
                        table.clear()
                    }
                    is Event.Probed -> {
                        val entry = table[event.sid] ?: continue
                        entry.probing = false
                        if (event.answeredBy != null) {
                            entry.listed = true
                            entry.reachable = true
                            entry.lastGoodProbe = now()
                            entry.participants = event.participants
                            entry.goodHost = event.answeredBy
                        } else {
                            entry.reachable = false
                        }
                    }
                    Event.Tick -> Unit
                }
                // Liveness, on every event: removal by age, then probes that are due.
                val time = now()
                table.entries.removeAll { (_, entry) -> time - (entry.lastGoodProbe ?: entry.firstSeen) >= removeAfterMillis }
                table.forEach { (sid, entry) -> if (!entry.probing && time >= entry.nextProbeAt) startProbe(sid, entry) }
                send(snapshot())
            }
        } finally {
            handle.cancel()
        }
    }.shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis), replay = 1)

    override fun nearbySessions(): Flow<NearbySessions> = shared

    override suspend fun addresses(sessionId: SessionId): List<HostAddress> {
        val found = withTimeoutOrNull(lookupTimeoutMillis) {
            shared.mapNotNull { nearby -> nearby.sessions.firstOrNull { it.session.id == sessionId && it.reachable } }.first()
        } ?: return emptyList()
        return listOf(found.session.address) + found.session.otherAddresses
    }

    private fun Entry.ordered(): List<String> = listOfNotNull(goodHost) + hosts.filter { it != goodHost }

    private fun toNearby(entry: Entry): NearbySession {
        val addresses = entry.ordered().map { HostAddress(it, entry.port) }
        val session = Session(
            id = SessionId(entry.record.sessionId),
            name = entry.record.name,
            hostName = entry.record.host,
            // `/health` counts everyone, the host included; a session card counts the students.
            participantCount = (entry.participants - 1).coerceAtLeast(0),
            address = addresses.first(),
            boardId = BoardId(InMemoryBoardRepository.SESSION_BOARD_PREFIX + entry.record.sessionId),
            otherAddresses = addresses.drop(1),
        )
        return NearbySession(session, entry.record.protocolVersion, entry.reachable, entry.record.pinRequired)
    }
}
