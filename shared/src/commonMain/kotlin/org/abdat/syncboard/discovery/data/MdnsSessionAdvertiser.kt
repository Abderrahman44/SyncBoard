package org.abdat.syncboard.discovery.data

import org.abdat.syncboard.discovery.application.MdnsFailure
import org.abdat.syncboard.discovery.application.MdnsPlatform
import org.abdat.syncboard.discovery.application.MdnsRegistrationListener
import org.abdat.syncboard.discovery.application.MdnsService
import org.abdat.syncboard.discovery.domain.ServiceRecord
import org.abdat.syncboard.session.application.Advertisement
import org.abdat.syncboard.session.application.SessionAdvertiser
import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import org.abdat.syncboard.session.domain.Session

/** Advertises a hosted session as `_syncboard._tcp` (session-discovery spec, design D3). Never throws. */
class MdnsSessionAdvertiser(
    private val platform: MdnsPlatform,
    private val log: (String) -> Unit = {},
) : SessionAdvertiser {

    override fun advertise(session: Session, pinRequired: Boolean): Advertisement {
        val record = ServiceRecord(PROTOCOL_VERSION, session.id.value, session.name, session.hostName, pinRequired)
        val service = MdnsService(
            type = ServiceRecord.SERVICE_TYPE,
            instance = ServiceRecord.instanceName(session.id.value),
            port = session.address.port,
            txt = record.encode(),
        )
        val handle = try {
            platform.register(service, object : MdnsRegistrationListener {
                override fun onRegistered() = log("MdnsRegistered")
                override fun onFailure(failure: MdnsFailure) = log("MdnsRegisterFailed($failure)")
            })
        } catch (e: Exception) {
            log("MdnsRegisterFailed(${e::class.simpleName})")
            return Advertisement {}
        }
        return Advertisement {
            try {
                handle.cancel()
            } catch (e: Exception) {
                log("MdnsUnregisterFailed(${e::class.simpleName})")
            }
        }
    }
}
