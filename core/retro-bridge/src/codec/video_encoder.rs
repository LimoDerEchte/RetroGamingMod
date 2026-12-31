use std::num::NonZeroUsize;
use retro_codec::{AsyncEncoder, Encoder};
use retro_codec::layout::Bytes;
use shiguredo_svt_av1::{ColorFormat, EncodeOptions, EncoderConfig, FrameData, RcMode};
use tracing::warn;
use yuv::{bgra_to_sharp_yuv420, BufferStoreMut, SharpYuvGammaTransfer, YuvPlanarImageMut, YuvRange, YuvStandardMatrix};
use crate::util::global::RUNTIME;

pub trait VideoEncoder: Send {
    fn new(width: u32, height: u32) -> Self where Self: Sized;
    fn submit_frame(&mut self, data: Vec<u8>);
    fn retrieve_packet(&mut self) -> Option<Vec<u8>>;
}

pub struct VideoEncoderRetroCodec {
    width: usize,
    encoder: AsyncEncoder,
}

impl VideoEncoderRetroCodec {
    pub fn new(width: u32, height: u32, enable_3d: bool) -> Self {
        let mut config = retro_codec::Config::new(width as usize, height as usize)
            .keyframe_interval(120);
        config.enable_3d = enable_3d;
        Self {
            width: width as usize,
            encoder: AsyncEncoder::new(
                Encoder::new(config).expect("Failed to initialize retro codec video encoder"),
                RUNTIME.handle()
            ),
        }
    }
}

impl VideoEncoder for VideoEncoderRetroCodec {
    fn new(width: u32, height: u32) -> Self
    {
        Self::new(width, height, false)
    }

    fn submit_frame(&mut self, data: Vec<u8>) {
        if let Err(e) = self.encoder.submit_from(Bytes::Bgra, data.as_slice(), self.width * 4) {
            warn!("Failed to encode video frame: {:?}", e)
        }
    }

    fn retrieve_packet(&mut self) -> Option<Vec<u8>> {
        self.encoder.retrieve()
    }
}

pub struct VideoEncoderAV1 {
    width: usize,
    height: usize,
    encoder: shiguredo_svt_av1::Encoder
}

impl VideoEncoder for VideoEncoderAV1 {
    fn new(width: u32, height: u32) -> Self {
        let mut config = EncoderConfig::new(width as usize, height as usize, ColorFormat::I420);

        // Realtime settings
        config.enc_mode = 12;
        config.rtc = Some(true);
        config.level_of_parallelism = Some(2);

        // FPS settings
        config.fps_numerator = 60;
        config.fps_denominator = 1;
        config.intra_period_length = NonZeroUsize::new(119);
        config.scene_change_detection = false;

        // Rate Control
        config.rate_control_mode = RcMode::Cbr;
        config.target_bit_rate = 3_000_000;

        Self {
            width: width as usize,
            height: height as usize,
            encoder: shiguredo_svt_av1::Encoder::new(config)
                .expect("Failed to initialize video encoder")
        }
    }

    fn submit_frame(&mut self, data: Vec<u8>) {
        let (chroma_width, chroma_height) = (self.width.div_ceil(2), self.height.div_ceil(2));

        let mut planar_image = YuvPlanarImageMut {
            width: self.width as u32, height: self.height as u32,
            y_plane: BufferStoreMut::Owned(vec![0u8; self.width * self.height]), y_stride: self.width as u32,
            u_plane: BufferStoreMut::Owned(vec![0u8; chroma_width * chroma_height]), u_stride: chroma_width as u32,
            v_plane: BufferStoreMut::Owned(vec![0u8; chroma_width * chroma_height]), v_stride: chroma_width as u32,
        };

        if let Err(err) = bgra_to_sharp_yuv420(
            &mut planar_image, data.as_slice(), self.width as u32 * 4,
            YuvRange::Limited, YuvStandardMatrix::Bt709, SharpYuvGammaTransfer::Rec709
        ) {
            warn!("Failed to create sharp yuv420 frame: {:?}", err);
            return;
        };

        let frame = FrameData::I420 {
            y: planar_image.y_plane.borrow(),
            u: planar_image.u_plane.borrow(),
            v: planar_image.v_plane.borrow(),
        };

        if let Err(err) = self.encoder.encode(&frame, &EncodeOptions { force_keyframe: false }) {
            warn!("Failed to submit video frame to SVT-AV1: {:?}", err);
        }
    }

    fn retrieve_packet(&mut self) -> Option<Vec<u8>> {
        match self.encoder.next_frame() {
            Ok(packet) => packet.map(|packet| packet.data().to_vec()),
            Err(err) => {
                warn!("Failed to retrieve video packet from SVT-AV1: {:?}", err);
                None
            }
        }
    }
}

impl Drop for VideoEncoderAV1 {
    fn drop(&mut self) {
        let _ = self.encoder.finish();
    }
}
