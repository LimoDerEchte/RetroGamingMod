use std::sync::atomic::AtomicBool;

#[repr(C)]
#[derive(Debug)]
pub struct SharedMemory {
    // Core to Bridge
    pub display_changed: bool,
    pub display_data: [u8; SharedMemory::DISPLAY_SIZE],

    pub audio_changed: AtomicBool,
    pub audio_data: [i16; SharedMemory::AUDIO_FRAME_SIZE],

    // Bridge to Core
    pub controls: [u16; 4], // Reserve 16 bit gamepad for 4 users

    pub shutdown_requested: bool,
}

impl SharedMemory {
    pub const DISPLAY_SIZE: usize = 4 * 720 * 480; // 480p ARGB
    pub const AUDIO_FRAME_SIZE: usize = 1920; // 20 ms at 48 kHz stereo
}
