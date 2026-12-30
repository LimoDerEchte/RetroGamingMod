use dashmap::DashMap;
use std::error::Error;
use std::net::UdpSocket;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use parking_lot::{Mutex, RwLock};
use renet::{ConnectionConfig, RenetClient};
use renet::DefaultChannel::ReliableOrdered;
use renet_netcode::{ClientAuthentication, ConnectToken, NetcodeClientTransport};
use tokio::task::JoinHandle;
use tokio::time::Instant;
use tracing::{error, info, warn};
use crate::network::network_definitions::PacketType;
use crate::util::audio::NativeAudio;
use crate::util::display::NativeDisplay;
use crate::util::global::RUNTIME;

static INSTANCE: RwLock<Option<RetroClient>> = RwLock::new(None);

static SHUTDOWN_REQUESTED: AtomicBool = AtomicBool::new(false);
static RUNNING_LOOPS: Mutex<Vec<JoinHandle<()>>> = Mutex::new(Vec::new());

pub struct RetroClient {
    client: Mutex<RenetClient>,
    transport: Mutex<NetcodeClientTransport>,

    displays: DashMap<i32, Mutex<NativeDisplay>>,
    audio: DashMap<i32, Mutex<NativeAudio>>,
    input_packet: Mutex<Option<Vec<u8>>>,
}

impl RetroClient {
    pub fn with_instance<T>(func: impl FnOnce(&RetroClient) -> Result<T, Box<dyn Error>>) -> Result<T, Box<dyn Error>> {
        if let Some(instance) = INSTANCE.read().as_ref() {
            return func(instance);
        }
        Err("Instance not found!".into())
    }

    pub fn with_display<T>(&self, id: i32, func: impl FnOnce(&mut NativeDisplay) -> Result<T, Box<dyn Error>>) -> Result<T, Box<dyn Error + '_>> {
        if let Some(display) = self.displays.get(&id) {
            return func(&mut display.lock());
        }
        Err(format!("Display not found: {}", id).into())
    }

    pub fn init(token: Vec<u8>) {
        let mut loops = RUNNING_LOOPS.lock();
        Self::stop_loops(&mut loops);

        INSTANCE.write().replace(RetroClient::new(token));
        loops.push(RUNTIME.spawn(Self::main_loop()));
        loops.push(RUNTIME.spawn(Self::video_receiving_loop()));
    }

    pub fn deinit() -> Result<(), Box<dyn Error>> {
        Self::stop_loops(&mut RUNNING_LOOPS.lock());
        info!("Disposed RetroClient instance: all loops finished");
        Ok(())
    }

    fn stop_loops(loops: &mut Vec<JoinHandle<()>>) {
        SHUTDOWN_REQUESTED.store(true, Ordering::Relaxed);
        for running in loops.drain(..) {
            if let Err(err) = RUNTIME.block_on(running) {
                error!("RetroClient loop ended unexpectedly: {:?}", err);
            }
        }
        INSTANCE.write().take();
    }

    fn new(token: Vec<u8>) -> Self {
        let now = SystemTime::now().duration_since(UNIX_EPOCH).unwrap();
        let token = ConnectToken::read(&mut token.as_slice()).unwrap();
        let socket = UdpSocket::bind("0.0.0.0:0").unwrap();
        let transport = NetcodeClientTransport::new(now, ClientAuthentication::Secure { connect_token: token }, socket).unwrap();

        SHUTDOWN_REQUESTED.store(false, Ordering::SeqCst);

        Self {
            client: Mutex::new(RenetClient::new(ConnectionConfig::default())),
            transport: Mutex::new(transport),

            displays: Default::default(),
            audio: Default::default(),
            input_packet: Mutex::new(None),
        }
    }

    pub fn register_id(&self, id: i32, width: i32, height: i32, video_codec: i32, display_data_ptr: i64, audio_codec: i32) {
        self.displays.insert(id, Mutex::new(NativeDisplay::new(width, height, video_codec, display_data_ptr)));
        self.audio.insert(id, Mutex::new(NativeAudio::new(audio_codec)));
    }

    pub fn unregister_id(&self, id: i32) {
        self.displays.remove(&id);
        self.audio.remove(&id);
    }

    pub fn read_audio(&self, id: i32, out: &mut [i16]) {
        match self.audio.get(&id) {
            Some(audio) => audio.lock().read(out),
            None => out.fill(0),
        }
    }

    pub fn send_input_data(&self, id: i32, port: i16, data: i16) {
        let mut pak = Vec::with_capacity(7);

        pak.push(PacketType::Controls as u8);
        pak.extend_from_slice(&id.to_le_bytes());
        pak.extend_from_slice(&port.to_le_bytes());
        pak.extend_from_slice(&data.to_le_bytes());

        let mut lock = self.input_packet.lock();
        *lock = Some(pak);
    }

    async fn main_loop() {
        let mut next = Instant::now();
        let delta = Duration::from_nanos(1_000_000_000 / 60);

        loop {
            next += delta;

            match Self::with_instance(|instance| {
                if SHUTDOWN_REQUESTED.load(Ordering::Relaxed) {
                    return Ok(false);
                }

                let mut client = instance.client.lock();
                let mut transport = instance.transport.lock();

                if client.is_disconnected() {
                    if let Some(reason) = client.disconnect_reason() {
                        info!("Client disconnected: {:?}", reason);
                    } else {
                        info!("Client disconnected (no specific reason given)");
                    }
                    return Ok(false);
                }

                transport.update(delta, &mut client)?;
                client.update(delta);

                while let Some(msg) = client.receive_message(ReliableOrdered) {
                    instance.handle_packet(msg.to_vec());
                }

                if let Some(packet) = { instance.input_packet.lock().take() } {
                    client.send_message(ReliableOrdered, packet);
                }

                transport.send_packets(&mut client)?;
                Ok(true)
            }) {
                Ok(true) => {},
                Ok(false) => { break; }
                Err(err) => {
                    error!("Failed clientside packet handling frame: {:?}", err);
                }
            }

            let now = Instant::now();
            if now > next {
                warn!("RetroClient main loop lagging behind!");
                next = now;
                tokio::task::yield_now().await;
            } else {
                tokio::time::sleep(next - now).await;
            }
        }

        Self::with_instance(|instance| {
            instance.client.lock().disconnect();

            SHUTDOWN_REQUESTED.store(true, Ordering::Relaxed);
            Ok(())
        }).expect("Failed to shutdown clientside connection");
    }

    fn handle_packet(&self, mut data: Vec<u8>) {
        let packet_type: PacketType = From::from(data[0]);
        data.remove(0);

        match packet_type {
            PacketType::VideoData => {
                let stream = i32::from_be_bytes([data.remove(0), data.remove(0), data.remove(0), data.remove(0)]);
                let _ = self.with_display(stream, |display| {
                    display.receive(data);
                    Ok(())
                });
            }
            PacketType::AudioData => {
                let stream = i32::from_be_bytes([data.remove(0), data.remove(0), data.remove(0), data.remove(0)]);
                if let Some(audio) = self.audio.get(&stream) {
                    audio.lock().receive(data);
                }
            }
            _ => {
                warn!("Received invalid packet type (client)")
            }
        }
    }

    async fn video_receiving_loop() {
        let mut next = Instant::now();
        let delta = Duration::from_micros(1000000 / 60);

        loop {
            next += delta;

            match Self::with_instance(|instance| {
                if SHUTDOWN_REQUESTED.load(Ordering::Relaxed) {
                    return Ok(false);
                }

                for display in instance.displays.iter() {
                    display.lock().try_transmit();
                }

                Ok(true)
            }) {
                Ok(true) => {},
                Ok(false) => { break; }
                Err(err) => {
                    error!("Failed clientside video reception frame: {:?}", err);
                }
            }

            let now = Instant::now();
            if now > next {
                warn!("RetroClient video reception loop lagging behind!");
                next = now;
                tokio::task::yield_now().await;
            } else {
                tokio::time::sleep(next - now).await;
            }
        }
    }

    pub fn is_connected(&self) -> bool {
        !self.client.lock().is_disconnected()
    }
}
