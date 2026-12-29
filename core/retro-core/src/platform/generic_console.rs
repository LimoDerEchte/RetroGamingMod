use crate::util::libretro::LibRetroCore;
use crate::util::reader::convert_data;
use parking_lot::Mutex;
use retro_shared::shared::shared_memory::SharedMemory;
use std::collections::VecDeque;
use std::path::Path;
use std::process::exit;
use std::ptr;
use std::sync::atomic::Ordering;
use std::sync::{Once, OnceLock};
use std::thread::JoinHandle;
use std::time::{Duration, Instant};
use tracing::warn;

static INSTANCE: OnceLock<GenericConsole> = OnceLock::new();

fn get_directory(file_path: &str) -> Option<String> {
    let path = Path::new(file_path);
    path.parent().map(|p| p.to_string_lossy().into_owned())
}

pub struct GenericConsole {
    shared_data: *mut SharedMemory,
    audio_buffer: Mutex<VecDeque<i16>>
}

unsafe impl Send for GenericConsole {}
unsafe impl Sync for GenericConsole {}

impl GenericConsole {
    const SAVE_DELAY_SECONDS: u64 = 30;
    const STOP_TIMEOUT_SECONDS: u64 = 5;

    pub fn init(data: *mut SharedMemory, core: &str, rom: &str, save: &str) -> Result<(), Box<dyn std::error::Error>> {
        LibRetroCore::construct_instance(core, get_directory(core).unwrap().as_str(), rom, save)?;

        let _ = INSTANCE.set(Self {
            shared_data: data,
            audio_buffer: Default::default(),
        });

        LibRetroCore::set_video_callback(|fmt, data, width, height, pitch| {
            let instance = INSTANCE.get().unwrap();

            if data.is_null() { return; }
            if width as usize * height as usize * 4 > SharedMemory::DISPLAY_SIZE {
                static OVERSIZED: Once = Once::new();
                OVERSIZED.call_once(|| warn!("Dropping frames larger than the display buffer: {}x{}", width, height));
                return;
            }
            convert_data(fmt, data, width, height, pitch, unsafe{ &mut *instance.shared_data }.display_data.as_mut_ptr());
            unsafe{ &mut *instance.shared_data }.display_changed = true;
        });

        LibRetroCore::set_audio_callback(|data, pitch| {
            let instance = INSTANCE.get().unwrap();
            let mut buffer = instance.audio_buffer.lock();

            let samples = pitch * 2;
            for i in 0..samples {
                buffer.push_back(unsafe {
                    ptr::read_unaligned(data.add(i))
                })
            }

            let excess = buffer.len().saturating_sub(SharedMemory::AUDIO_FRAME_SIZE * 5);
            buffer.drain(..excess);

            let data = unsafe{ &mut *instance.shared_data }.audio_data.as_mut_ptr();
            while !unsafe{ &*instance.shared_data }.audio_changed.load(Ordering::Acquire) && buffer.len() >= SharedMemory::AUDIO_FRAME_SIZE {
                for i in 0..SharedMemory::AUDIO_FRAME_SIZE {
                    unsafe {
                        ptr::write_unaligned(data.add(i), buffer.pop_front().unwrap());
                    }
                }
                unsafe{ &*instance.shared_data }.audio_changed.store(true, Ordering::Release);
            }
            pitch
        });

        LibRetroCore::set_input_callback(|port, id| {
            let instance = INSTANCE.get().unwrap();

            match unsafe{ &*instance.shared_data }.controls.get(port as usize).map_or(0, |c| c.checked_shr(id).unwrap_or(0) & 1) {
                1 => 0x7FFF,
                _ => 0,
            }
        });

        LibRetroCore::init()?;
        Ok(())
    }

    pub fn run() {
        Self::core_loop(std::thread::spawn(LibRetroCore::run_core))
    }

    fn core_loop(core_thread: JoinHandle<()>) {
        let save_delay = Duration::from_secs(Self::SAVE_DELAY_SECONDS);
        let wait_delay = Duration::from_millis(300);
        let mut next = Instant::now() + save_delay;

        loop {
            let now = Instant::now();
            if now >= next {
                LibRetroCore::save_game();
                next += save_delay;
            }

            {
                let instance = INSTANCE.get().unwrap();
                if unsafe{ &mut *instance.shared_data }.shutdown_requested {
                    break;
                }
            }

            std::thread::sleep(wait_delay);
        }

        LibRetroCore::request_stop();
        let stop_deadline = Instant::now() + Duration::from_secs(Self::STOP_TIMEOUT_SECONDS);
        while !core_thread.is_finished() && Instant::now() < stop_deadline {
            std::thread::sleep(Duration::from_millis(5));
        }

        LibRetroCore::save_game();
        if core_thread.is_finished() {
            LibRetroCore::deinit();
        } else {
            warn!("Core did not stop in time, skipping deinit");
        }
        exit(0);
    }
}
