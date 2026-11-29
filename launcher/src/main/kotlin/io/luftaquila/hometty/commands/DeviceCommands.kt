package io.luftaquila.hometty.commands

import android.provider.Settings as AndroidSettings
import io.luftaquila.hometty.core.CliUsageException
import io.luftaquila.hometty.core.Commands
import io.luftaquila.hometty.platform.DeviceAccess
import io.luftaquila.hometty.platform.DeviceControls
import io.luftaquila.hometty.platform.DeviceStatus
import io.luftaquila.hometty.platform.LocationAccess
import javax.inject.Inject
import javax.inject.Provider

/** `help` section Device: radios, screen, sound, torch, location and status. */
class DeviceCommands
@Inject
constructor(
    private val device: Provider<DeviceAccess>,
    private val controls: Provider<DeviceControls>,
    private val location: Provider<LocationAccess>,
    private val status: Provider<DeviceStatus>,
) : CommandGroup {
    override val commands =
        listOf(
            // Apps cannot switch these: each opens its settings.
            command(Commands.wifi) { device.get().settings(AndroidSettings.Panel.ACTION_WIFI) },
            command(Commands.bluetooth) {
                device.get().settings(AndroidSettings.ACTION_BLUETOOTH_SETTINGS)
            },
            command(Commands.data) { device.get().settings(AndroidSettings.ACTION_DATA_ROAMING_SETTINGS) },
            command(Commands.airplane) {
                device.get().settings(AndroidSettings.ACTION_AIRPLANE_MODE_SETTINGS)
            },
            command(Commands.brightness) { out(controls.get().brightness(operand())) },
            command(Commands.volume) { out(controls.get().volume(operands.firstOrNull())) },
            command(Commands.flash) { out(controls.get().flash(operands.firstOrNull())) },
            command(Commands.vibrate) {
                val milliseconds =
                    operands.firstOrNull()?.let {
                        it.toLongOrNull() ?: throw CliUsageException("vibrate: expected 1-5000 milliseconds")
                    } ?: 100
                controls.get().vibrate(milliseconds)
                out("vibrated: $milliseconds ms")
            },
            command(Commands.location) { out(location.get().location()) },
            command(Commands.status) {
                out(status.get().status().entries.joinToString("\n") { "${it.key}: ${it.value}" })
            },
        )
}
