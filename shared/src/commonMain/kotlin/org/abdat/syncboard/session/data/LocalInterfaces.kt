package org.abdat.syncboard.session.data

import org.abdat.syncboard.session.domain.NetworkInterfaceInfo

/**
 * The IPv4 addresses of this device's network interfaces that are up, as the platform reports them,
 * unranked (`AddressRanking` orders them). Empty when the platform refuses to list them.
 */
expect fun localIpv4Interfaces(): List<NetworkInterfaceInfo>
