package dev.danielclements.puck

import dev.atvremote.protocol.discovery.AppleTvDevice

/**
 * What the device list shows: everything discovery [found], then every [saved]
 * TV it did not. One entry per credential key, because the list is keyed on it
 * and a repeat would crash it.
 */
fun mergeDevices(found: List<AppleTvDevice>, saved: List<AppleTvDevice>): List<AppleTvDevice> =
    (found + saved).distinctBy { it.credentialKey }
