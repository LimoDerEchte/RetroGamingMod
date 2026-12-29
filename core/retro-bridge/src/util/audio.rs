use std::collections::VecDeque;
use retro_shared::shared::shared_memory::SharedMemory;
use tracing::warn;
use crate::codec::audio_decoder::{AudioDecoder, AudioDecoderOpus};

pub struct NativeAudio {
    decoder: Box<dyn AudioDecoder>,
    samples: VecDeque<i16>,

    buffering: bool,
    lowest_fill: usize,
    reads: u32,
}

impl NativeAudio {
    const PACKET_SAMPLES: usize = SharedMemory::AUDIO_FRAME_SIZE / 2;
    const TARGET_FILL: usize = Self::PACKET_SAMPLES * 2;
    const MAX_FILL: usize = Self::PACKET_SAMPLES * 25;
    const READS_PER_CHECK: u32 = 100;

    pub fn new(codec: i32) -> Self {
        Self {
            decoder: Box::new(match codec {
                0 => AudioDecoderOpus::new(),
                _ => {
                    warn!("Invalid audio codec supplied (ID {:?}). Falling back to Opus", codec);
                    AudioDecoderOpus::new()
                }
            }),
            samples: VecDeque::new(),
            buffering: true,
            lowest_fill: usize::MAX,
            reads: 0,
        }
    }

    pub fn receive(&mut self, pak: Vec<u8>) {
        match self.decoder.decode_frame(pak) {
            Ok(stereo) => {
                self.samples.extend(stereo.chunks_exact(2).map(|s| ((s[0] as i32 + s[1] as i32) / 2) as i16));
                if self.samples.len() > Self::MAX_FILL {
                    self.shrink_to(Self::TARGET_FILL);
                }
            }
            Err(err) => warn!("Failed to decode audio packet: {:?}", err),
        }
    }

    pub fn read(&mut self, out: &mut [i16]) {
        if self.buffering && self.samples.len() < Self::TARGET_FILL.max(out.len()) {
            out.fill(0);
            return;
        }

        let available = out.len().min(self.samples.len());
        for (target, sample) in out.iter_mut().zip(self.samples.drain(..available)) {
            *target = sample;
        }
        out[available..].fill(0);
        self.buffering = available < out.len();

        self.lowest_fill = self.lowest_fill.min(self.samples.len());
        self.reads += 1;
        if self.reads >= Self::READS_PER_CHECK {
            if self.lowest_fill > Self::TARGET_FILL {
                self.shrink_to(self.samples.len() - self.lowest_fill + Self::TARGET_FILL / 2);
            }
            self.lowest_fill = usize::MAX;
            self.reads = 0;
        }
    }

    fn shrink_to(&mut self, len: usize) {
        self.samples.drain(..self.samples.len().saturating_sub(len));
    }
}
