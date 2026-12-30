use dav1d::PlanarImageComponent;
use retro_codec::{AsyncDecoder, Decoder};
use retro_codec::layout::Bytes;
use tracing::warn;
use yuv::{yuv420_to_rgba, YuvPlanarImage, YuvRange, YuvStandardMatrix};
use crate::util::global::RUNTIME;

pub trait VideoDecoder: Send {
    fn new(width: u32, height: u32) -> Self where Self: Sized;
    fn submit_packet(&mut self, data: Vec<u8>);
    fn retrieve_frame(&mut self) -> Option<Vec<u8>>;
}

pub struct VideoDecoderRetroCodec {
    decoder: AsyncDecoder<Bytes>,
}

impl VideoDecoder for VideoDecoderRetroCodec {
    fn new(width: u32, height: u32) -> Self
    {
        Self {
            decoder: AsyncDecoder::new(
                Decoder::with_max_size(width as usize, height as usize),
                Bytes::Rgba, RUNTIME.handle()
            )
        }
    }

    fn submit_packet(&mut self, data: Vec<u8>) {
        if let Err(e) = self.decoder.submit(data) {
            warn!("Failed to submit packet: {:?}", e);
        }
    }

    fn retrieve_frame(&mut self) -> Option<Vec<u8>> {
        self.decoder.retrieve().and_then(|result| {
            result.map(|frame| frame.data).inspect_err(|e| {
                warn!("Failed to retrieve frame: {:?}", e);
            }).ok()
        })
    }
}

pub struct VideoDecoderAV1 {
    width: u32,
    height: u32,
    decoder: dav1d::Decoder,
}

impl VideoDecoder for VideoDecoderAV1 {
    fn new(width: u32, height: u32) -> Self {
        let mut settings = dav1d::Settings::new();
        settings.set_n_threads(4);
        settings.set_max_frame_delay(1);

        Self {
            width,
            height,
            decoder: dav1d::Decoder::with_settings(&settings)
                .expect("Failed to initialize video decoder")
        }
    }

    fn submit_packet(&mut self, data: Vec<u8>) {
        while self.decoder.send_pending_data().is_err_and(|err| err.is_again()) { let _ = self.decoder.get_picture(); }
        if self.decoder.send_data(data, None, None, None).is_err() {
            warn!("Failed to submit video packet to dav1d");
        }
    }

    fn retrieve_frame(&mut self) -> Option<Vec<u8>> {
        let mut data = match self.decoder.get_picture() {
            Ok(picture) => picture,
            Err(_) => return None,
        };

        while let Ok(picture) = self.decoder.get_picture() {
            data = picture;
        }

        let planar_image = YuvPlanarImage {
            y_plane: &data.plane(PlanarImageComponent::Y), y_stride: data.stride(PlanarImageComponent::Y),
            u_plane: &data.plane(PlanarImageComponent::U), u_stride: data.stride(PlanarImageComponent::U),
            v_plane: &data.plane(PlanarImageComponent::V), v_stride: data.stride(PlanarImageComponent::V),
            width: self.width, height: self.height,
        };

        let mut bgr = vec![0u8; (self.width * self.height * 4) as usize];

        if let Err(err) = yuv420_to_rgba(
            &planar_image, bgr.as_mut_slice(), self.width * 4,
            YuvRange::Limited, YuvStandardMatrix::Bt709
        ) {
            warn!("Failed to convert yuv420 to bgr: {:?}", err);
            return None;
        }

        Some(bgr)
    }
}
