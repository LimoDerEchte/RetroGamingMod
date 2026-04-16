
pub static RETRO_PROTOCOL: u64 = 0xFA88;

pub enum PacketType {
    VideoData = 0x01,
    AudioData = 0x02,
    Controls  = 0x03,
    Invalid = 0xFF,
}

impl From<u8> for PacketType {
    fn from(v: u8) -> Self {
        match v {
            0x01 => PacketType::VideoData,
            0x02 => PacketType::AudioData,
            0x03 => PacketType::Controls,
            _ => PacketType::Invalid,
        }
    }
}
