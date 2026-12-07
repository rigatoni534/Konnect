package com.konnect.app.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Bumped whenever the wire format changes incompatibly. */
const val PROTOCOL_VERSION = 2

/**
 * Feature revision, sent in [Hello.revision]. Unlike [PROTOCOL_VERSION] it doesn't have to match:
 * packets (and enum values) added in a revision are only sent to peers that report at least that
 * revision. Older peers ignore the field and get 0.
 *  - 3: Konnect 3.1 (notification actions/replies, SMS, calls, files, now playing, gallery).
 */
const val PROTOCOL_REVISION = 3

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
    /** See [PROTOCOL_REVISION]. Peers older than Konnect 3.1 don't send it. */
    val revision: Int = 0,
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
    val mobileDataOn: Boolean = false,
    val airplaneOn: Boolean = false,
    val locationOn: Boolean = false,
    val brightness: Float = -1f, // 0..1, -1 unknown
    val adbConnected: Boolean = false,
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
    val telephony: Boolean = false,
    val camera: Boolean = false,
    /** In-app ADB (Wireless debugging) is available on this device. */
    val adbSupported: Boolean = false,
    // ---- revision 3 ----
    /** Can share its text messages (has telephony + SMS permissions granted). */
    val sms: Boolean = false,
    /** Can report incoming calls (has telephony + phone state permission granted). */
    val calls: Boolean = false,
    /** Can share its photo gallery (has photo permission granted). */
    val gallery: Boolean = false,
    /** Can report what's playing (notification access granted, so media sessions are readable). */
    val mediaSessions: Boolean = false,
)

/** Remote-control actions. */
@Serializable
enum class Action {
    WIFI_SET, BLUETOOTH_SET, DND_SET, TORCH_SET, RINGER_CYCLE, MEDIA_VOLUME_SET,
    MEDIA_PLAY_PAUSE, MEDIA_NEXT, MEDIA_PREVIOUS, FIND_DEVICE, STOP_FIND_DEVICE,
    OPEN_INTERNET_PANEL,
    // Need ADB on the target device:
    MOBILE_DATA_SET, AIRPLANE_SET, LOCATION_SET, BRIGHTNESS_SET, LOCK_SCREEN, WAKE_SCREEN,
    // ---- revision 3 (only sent to peers with revision >= 3) ----
    /** Seek the current media session; value = position in seconds. */
    MEDIA_SEEK,
    /** Silence the ringing phone. */
    CALL_SILENCE,
    /** Decline/end the current call. */
    CALL_DECLINE,
}

/** Actions added after the first protocol-2 release, with the revision that introduced them. */
fun Action.minRevision(): Int = when (this) {
    Action.MEDIA_SEEK, Action.CALL_SILENCE, Action.CALL_DECLINE -> 3
    else -> 0
}

enum class RemoteFeature(val label: String) {
    SHELL("run commands"), SCREEN("view and control the screen"), CAMERA("use the camera"),
    // ---- revision 3 ----
    MESSAGES("read and send your text messages"), PHOTOS("browse and download your photos"),
}

enum class CallStateType { RINGING, ACTIVE, ENDED, MISSED }

enum class ScreenInputType { TAP, LONG_PRESS, SWIPE, KEY, TEXT }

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

    // ---- Remote shell (runs through the target's in-app ADB) ----
    @Serializable @SerialName("sh")
    data class ShellRequest(val id: Long, val command: String) : Packet

    @Serializable @SerialName("sh_res")
    data class ShellResponse(val id: Long, val output: String, val exitCode: Int) : Packet

    // ---- Remote screen ----
    @Serializable @SerialName("scr_start")
    data class ScreenStart(val maxWidth: Int = 720) : Packet

    @Serializable @SerialName("scr_stop")
    data object ScreenStop : Packet

    @Serializable @SerialName("scr_frame")
    data class ScreenFrame(val jpeg: String, val width: Int, val height: Int) : Packet

    /** Coordinates are normalized 0..1 so the viewer doesn't need the real resolution. */
    @Serializable @SerialName("scr_in")
    data class ScreenInput(
        val type: ScreenInputType,
        val x: Float = 0f, val y: Float = 0f, val x2: Float = 0f, val y2: Float = 0f,
        val durationMs: Int = 0, val key: String = "", val text: String = "",
    ) : Packet

    // ---- Remote camera ----
    @Serializable @SerialName("cam_start")
    data class CameraStart(val front: Boolean = false) : Packet

    @Serializable @SerialName("cam_stop")
    data object CameraStop : Packet

    @Serializable @SerialName("cam_frame")
    data class CameraFrame(val jpeg: String) : Packet

    @Serializable @SerialName("cam_shoot")
    data object CameraTakePhoto : Packet

    @Serializable @SerialName("cam_photo")
    data class CameraPhoto(val jpeg: String, val time: Long) : Packet

    /** Errors/state changes for screen and camera sessions. */
    @Serializable @SerialName("remote_state")
    data class RemoteState(val feature: RemoteFeature, val active: Boolean, val message: String = "") : Packet

    // =========================================================================================
    // Revision 3 packets. Only send these when ConnectionManager.peerSupports(3) is true.
    // =========================================================================================

    // ---- Notification actions & replies ----
    /** Run action [index] of the other side's notification [key]; [reply] fills its RemoteInput. */
    @Serializable @SerialName("notif_act")
    data class NotificationAction(val key: String, val index: Int, val reply: String? = null) : Packet

    // ---- SMS (viewer asks, phone answers; needs RemoteFeature.MESSAGES consent on the phone) ----
    @Serializable @SerialName("sms_threads_req")
    data class SmsThreadsRequest(val limit: Int = 50) : Packet

    @Serializable @SerialName("sms_threads")
    data class SmsThreads(val threads: List<SmsThread>) : Packet

    @Serializable @SerialName("sms_msgs_req")
    data class SmsMessagesRequest(val threadId: Long, val limit: Int = 100) : Packet

    @Serializable @SerialName("sms_msgs")
    data class SmsMessages(val threadId: Long, val messages: List<Sms>) : Packet

    @Serializable @SerialName("sms_send")
    data class SmsSend(val id: Long, val address: String, val body: String) : Packet

    @Serializable @SerialName("sms_send_res")
    data class SmsSendResult(val id: Long, val ok: Boolean, val message: String = "") : Packet

    /** Pushed by the phone when a message arrives or is sent (only after consent was given). */
    @Serializable @SerialName("sms_new")
    data class SmsReceived(val sms: Sms) : Packet

    // ---- Calls (phone -> other device) ----
    @Serializable @SerialName("call")
    data class CallState(val state: CallStateType, val number: String = "", val name: String = "") : Packet

    // ---- File transfer (either direction) ----
    /** Starts a transfer. [galleryId] is set when this answers a [GalleryFetch]. */
    @Serializable @SerialName("file_start")
    data class FileStart(
        val id: Long, val name: String, val size: Long, val mime: String,
        val galleryId: Long? = null,
    ) : Packet

    /** One chunk (at most 256 KiB before base64), in order. */
    @Serializable @SerialName("file_chunk")
    data class FileChunk(val id: Long, val seq: Int, val data: String) : Packet

    /** Ends a transfer. [sha256] is hex of the whole file. */
    @Serializable @SerialName("file_end")
    data class FileEnd(val id: Long, val sha256: String) : Packet

    /** Either side cancels a transfer. */
    @Serializable @SerialName("file_cancel")
    data class FileCancel(val id: Long, val reason: String = "") : Packet

    // ---- Now playing (either direction) ----
    @Serializable @SerialName("now_playing")
    data class NowPlaying(val media: MediaInfo) : Packet

    @Serializable @SerialName("now_playing_clear")
    data object NowPlayingCleared : Packet

    // ---- Photo gallery (viewer asks, phone answers; needs RemoteFeature.PHOTOS consent) ----
    @Serializable @SerialName("gal_req")
    data class GalleryRequest(val offset: Int = 0, val limit: Int = 60) : Packet

    @Serializable @SerialName("gal_page")
    data class GalleryPage(val offset: Int, val items: List<GalleryItem>, val total: Int) : Packet

    /** Ask for full-size copies; each arrives as a file transfer with [FileStart.galleryId]. */
    @Serializable @SerialName("gal_fetch")
    data class GalleryFetch(val ids: List<Long>) : Packet
}

@Serializable
data class NotifAction(
    val index: Int,
    val title: String,
    /** The action takes free-text input (a "Reply" button). */
    val isReply: Boolean = false,
)

@Serializable
data class SmsThread(
    val threadId: Long,
    val address: String,
    /** Contact name, or empty when unknown. */
    val name: String = "",
    val snippet: String = "",
    val date: Long = 0,
    val unread: Boolean = false,
)

@Serializable
data class Sms(
    val id: Long,
    val threadId: Long,
    val address: String,
    val body: String,
    val date: Long,
    /** True when this phone sent it (Telephony.Sms.MESSAGE_TYPE_SENT/OUTBOX). */
    val outgoing: Boolean,
    val read: Boolean = true,
    /** Contact name for [address], or empty. */
    val name: String = "",
)

@Serializable
data class MediaInfo(
    val title: String,
    val artist: String = "",
    val album: String = "",
    /** App that's playing, e.g. "Spotify". */
    val app: String = "",
    /** Album art, JPEG base64 (<= 256 px), or null when unchanged/unknown. */
    val art: String? = null,
    /** Stable id of the art, so the receiver can keep the last image when [art] is null. */
    val artKey: String = "",
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    val playing: Boolean = false,
    /** Playback speed, used with [at] to work out the position between updates. */
    val speed: Float = 1f,
    /** Sender's System.currentTimeMillis() when [positionMs] was read. */
    val at: Long = 0,
    val canSeek: Boolean = false,
)

@Serializable
data class GalleryItem(
    val id: Long,
    val name: String,
    val date: Long,
    val width: Int,
    val height: Int,
    val size: Long,
    /** JPEG thumbnail base64, <= 256 px on the long side. */
    val thumb: String,
)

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
    /** Revision 3: up to 3 action buttons (Reply, Mark as read, ...). */
    val actions: List<NotifAction> = emptyList(),
)

/**
 * Decodes one packet, or returns null when it's of a type (or uses an enum value) this version
 * doesn't know, which happens when the other device runs a newer Konnect.
 */
fun decodePacket(json: String): Packet? = try {
    KonnectJson.decodeFromString(Packet.serializer(), json)
} catch (e: SerializationException) {
    null
} catch (e: IllegalArgumentException) {
    null
}

/** The lowest peer [Hello.revision] that understands this packet. */
fun Packet.minRevision(): Int = when (this) {
    is Packet.Command -> action.minRevision()
    is Packet.RemoteState -> if (feature == RemoteFeature.MESSAGES || feature == RemoteFeature.PHOTOS) 3 else 0
    is Packet.NotificationAction,
    is Packet.SmsThreadsRequest, is Packet.SmsThreads, is Packet.SmsMessagesRequest, is Packet.SmsMessages,
    is Packet.SmsSend, is Packet.SmsSendResult, is Packet.SmsReceived,
    is Packet.CallState,
    is Packet.FileStart, is Packet.FileChunk, is Packet.FileEnd, is Packet.FileCancel,
    is Packet.NowPlaying, Packet.NowPlayingCleared,
    is Packet.GalleryRequest, is Packet.GalleryPage, is Packet.GalleryFetch -> 3
    else -> 0
}
