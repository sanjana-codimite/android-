package com.crispstatus.app.domain

/**
 * Single source of truth for every WhatsApp-dependent number.
 *
 * WhatsApp does not publish its Status compression rules and they change, so the owner tunes these
 * after testing (CLAUDE.md section 9). Changing a default must only need an edit here or in
 * [Presets]. Settings can override some of them on the phone (see [Limits]).
 */
object StatusSpec {
    // WhatsApp Help Center: Status videos can be up to 90 s (checked Dec 2026). Re-check if WhatsApp changes it.
    const val MAX_STATUS_SECONDS = 90

    // Size budget per status part. Not officially documented; 16 MB is the widely reported media cap.
    // The owner calibrates this (CLAUDE.md section 9).
    const val SIZE_BUDGET_BYTES = 16L * 1024 * 1024

    // Container overhead + encoder overshoot.
    const val SIZE_SAFETY_FACTOR = 0.92

    // Status plays at 30 fps at most; higher source rates only cost bits.
    const val TARGET_FPS = 30f

    // AAC at 128 kbps: clean on phone speakers and under 10% of the budget.
    const val AUDIO_BITRATE_BPS = 128_000

    // Below this, 720p H.264 turns visibly blocky: recommend split mode.
    const val MIN_USEFUL_VIDEO_BPS = 800_000

    // Part lengths offered in split mode (never longer than MAX_STATUS_SECONDS).
    val SPLIT_OPTIONS_SECONDS = listOf(30, 60, 90)

    // A shorter tail merges into the previous part when the result still fits in one status.
    const val MIN_LAST_PART_SECONDS = 3

    // Photo as image (JPEG): WhatsApp downsizes photos to roughly this long side anyway.
    const val PHOTO_LONG_SIDE_PX = 1600
    const val PHOTO_JPEG_QUALITY = 90

    // Photo as video: a portrait still clip, the shape Status shows full screen.
    const val PHOTO_AS_VIDEO_DEFAULT_SECONDS = 6
    const val PHOTO_AS_VIDEO_MIN_SECONDS = 3
    const val PHOTO_AS_VIDEO_MAX_SECONDS = 30
    const val PHOTO_AS_VIDEO_WIDTH = 720
    const val PHOTO_AS_VIDEO_HEIGHT = 1280
    const val PHOTO_AS_VIDEO_BPS = 3_000_000 // plenty for a still image

    // "Fit 9:16" frame for videos: Status is a full-screen portrait view.
    const val STATUS_ASPECT_WIDTH = 9
    const val STATUS_ASPECT_HEIGHT = 16

    // Cloud delivery (CLAUDE.md section 13). Meta's WhatsApp Cloud API media docs (checked Dec 2026):
    // video/mp4 up to 16 MB, image/jpeg up to 5 MB. When Cloud delivery is set up, the size budget
    // is capped at CLOUD_MAX_BYTES (the planner's SIZE_SAFETY_FACTOR still applies on top).
    const val CLOUD_MAX_BYTES = 16_000_000L
    const val CLOUD_MAX_IMAGE_BYTES = 5_000_000L

    // At 16 MB a 30 s part gets about 4 Mbps (a 90 s part only about 1.3 Mbps): the Cloud default.
    const val CLOUD_DEFAULT_SPLIT_SECONDS = 30

    // The customer service window that a message from the owner opens (Meta's docs). The app can
    // only estimate it: the API decides.
    const val CLOUD_WINDOW_HOURS = 24

    // Quality lab (CLAUDE.md Phase 8): one clip exported at these settings to see how WhatsApp's
    // phone app re-encodes each. All editable in Settings → Quality lab.
    val LAB_LADDER_KBPS = listOf(800, 1000, 1500, 2000, 2500, 3500)
    const val LAB_CLIP_SECONDS = 15 // length of the bitrate variants
    const val LAB_LENGTH_TEST_KBPS = 1500 // this bitrate is also exported at the lengths below
    val LAB_LENGTH_TEST_SECONDS = listOf(30, 60)
    const val LAB_SHORT_SIDE_PX = 720
    val LAB_FPS_OPTIONS = listOf(24, 25, 30)
    // AAC-LC 44.1 kHz stereo 128 kbps: the audio WhatsApp itself sends.
    const val LAB_AUDIO_SAMPLE_RATE_HZ = 44_100
    const val LAB_AUDIO_BPS = 128_000

    // Where WhatsApp keeps the compressed copies of videos you send (Android 11+ layout, Dec 2026).
    // The Inspector opens the file picker here to compare a sent file with WhatsApp's copy.
    const val WHATSAPP_SENT_VIDEO_DIR = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Sent"
    const val WHATSAPP_BUSINESS_SENT_VIDEO_DIR =
        "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Video/Sent"

    // Meta's health check runs before every Send via Cloud; its answer is reused this long (CLAUDE.md 13.4.1).
    const val CLOUD_HEALTH_CACHE_MINUTES = 10
}
