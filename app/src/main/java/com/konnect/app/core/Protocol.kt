package com.konnect.app.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Bumped whenever the wire format changes incompatibly. */
const val PROTOCOL_VERSION = 1

val KonnectJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "t"
}

/** First (plaintext) frame each side sends. Carries the ephemeral ECDH public key. */
@Serializable
data class Hello(
    val protocol: Int = PROTOCOL_VERSION,
    val deviceId: String,
    val name: String,
    val kind: DeviceKind,
    /** X.509-encoded ephemeral P-256 public key, base64. */
    val publicKey: String,
    /** 16 random bytes, base64. */
    val nonce: String,
)

@Serializable
enum class DeviceKind { PHONE, TABLET, CHROMEBOOK }

/** Everything shown on the "device" card and used to enable/disable controls. */
@Serializable
data class DeviceStatus(
    val name: String = "",
    val kind: DeviceKind = DeviceKind.PHONE,
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    val batteryTempC: Float? = null,
    val wifiOn: Boolean = false,
    val bluetoothOn: Boolean = false,
    val network: String = "",
    val dndOn: Boolean = false,
    val ringerMode: Int = 2, // AudioManager.RINGER_MODE_NORMAL
    val mediaVolume: Float = 0f, // 0..1
    val torchOn: Boolean = false,
    val caps: Capabilities = Capabilities(),
)

@Serializable
data class Capabilities(
    val torch: Boolean = false,
    val ringer: Boolean = true,
    /** Wi-Fi can be switched directly (otherwise the system panel is shown on the device). */
    val directWifi: Boolean = false,
    val directBluetooth: Boolean = false,
    val dnd: Boolean = false,
    val notificationMirror: Boolean = false,
)

/** Remote-control actions. */
@Serializable
enum class Action {
    WIFI_SET, BLUETOOTH_SET, DND_SET, TORCH_SET, RINGER_CYCLE, MEDIA_VOLUME_SET,
    MEDIA_PLAY_PAUSE, MEDIA_NEXT, MEDIA_PREVIOUS, FIND_DEVICE, STOP_FIND_DEVICE,
    OPEN_INTERNET_PANEL,
}

@Serializable
sealed interface Packet {
    @Serializable @SerialName("pair")
    data class PairDecision(val accepted: Boolean) : Packet

    @Serializable @SerialName("status")
    data class Status(val status: DeviceStatus) : Packet

    @Serializable @SerialName("clip")
    data class Clipboard(val text: String, val time: Long) : Packet

    @Serializable @SerialName("notif")
    data class NotificationPosted(val notification: MirroredNotification) : Packet

    @Serializable @SerialName("notif_rm")
    data class NotificationRemoved(val key: String) : Packet

    /** Ask the other side to dismiss one of its own notifications. */
    @Serializable @SerialName("notif_dismiss")
    data class DismissNotification(val key: String) : Packet

    @Serializable @SerialName("cmd")
    data class Command(val id: Long, val action: Action, val value: Float? = null) : Packet

    @Serializable @SerialName("cmd_result")
    data class CommandResult(val id: Long, val action: Action, val ok: Boolean, val message: String = "") : Packet

    @Serializable @SerialName("ping")
    data class Ping(val time: Long) : Packet

    @Serializable @SerialName("pong")
    data class Pong(val time: Long) : Packet

    @Serializable @SerialName("bye")
    data object Bye : Packet
}

@Serializable
data class MirroredNotification(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val time: Long,
    /** Small PNG of the app icon, base64. */
    val iconPng: String? = null,
)
