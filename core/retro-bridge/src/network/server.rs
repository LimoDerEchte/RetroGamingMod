use crate::network::network_definitions::{PacketType, RETRO_PROTOCOL};
use rand::TryRng;
use renet::{ClientId, ConnectionConfig, RenetServer};
use renet_netcode::{ConnectToken, NetcodeServerTransport, ServerAuthentication, ServerConfig};
use std::error::Error;
use std::net::{SocketAddr, UdpSocket};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use parking_lot::{Mutex, RwLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use renet::DefaultChannel::ReliableOrdered;
use tokio::task::JoinHandle;
use tokio::time::Instant;
use tracing::{error, info, warn};
use crate::platform::generic_console::ConsoleRegistry;
use crate::util::global::RUNTIME;

static INSTANCE: RwLock<Option<RetroServer>> = RwLock::new(None);

static SHUTDOWN_REQUESTED: AtomicBool = AtomicBool::new(false);
static RUNNING_LOOPS: Mutex<Vec<JoinHandle<()>>> = Mutex::new(Vec::new());
static CLIENT_ID_INCREMENTOR: AtomicU64 = AtomicU64::new(0);

pub struct RetroServer {
    server: Mutex<RenetServer>,
    transport: Mutex<NetcodeServerTransport>,

    public_addresses: Vec<SocketAddr>,
    private_key: [u8; 32],
}

impl RetroServer {
    pub fn with_instance<T>(func: impl FnOnce(&RetroServer) -> Result<T, Box<dyn Error>>) -> Result<T, Box<dyn Error>> {
        if let Some(instance) = INSTANCE.read().as_ref() {
            return func(instance);
        }
        Err("Instance not found!".into())
    }

    pub fn init(max_users: i32, bind: &str, addresses: Vec<String>) -> Result<(), Box<dyn Error>> {
        let mut loops = RUNNING_LOOPS.lock();
        Self::stop_loops(&mut loops);

        INSTANCE.write().replace(RetroServer::new(max_users, bind, addresses)?);
        loops.push(RUNTIME.spawn(Self::main_loop()));
        loops.push(RUNTIME.spawn(Self::video_packing_loop()));
        Ok(())
    }

    pub fn deinit() -> Result<(), Box<dyn Error>> {
        info!("Waiting for server shutdown");
        Self::stop_loops(&mut RUNNING_LOOPS.lock());
        info!("Disposed RetroServer instance: all loops finished");
        Ok(())
    }

    fn stop_loops(loops: &mut Vec<JoinHandle<()>>) {
        SHUTDOWN_REQUESTED.store(true, Ordering::Relaxed);
        for running in loops.drain(..) {
            if let Err(err) = RUNTIME.block_on(running) {
                error!("RetroServer loop ended unexpectedly: {:?}", err);
            }
        }
        INSTANCE.write().take();
    }

    fn new(max_users: i32, bind: &str, addresses: Vec<String>) -> Result<Self, Box<dyn Error>> {
        let mut public_addresses: Vec<SocketAddr> = Vec::with_capacity(addresses.len());
        for address in addresses {
            public_addresses.push(address.parse()?)
        }

        let mut private_key = [0u8; 32];
        rand::rng().try_fill_bytes(private_key.as_mut())?;

        let socket = UdpSocket::bind(bind)?;
        let config = ServerConfig {
            current_time: SystemTime::now().duration_since(UNIX_EPOCH)?,
            max_clients: max_users as usize,
            protocol_id: RETRO_PROTOCOL,
            public_addresses: public_addresses.clone(),
            authentication: ServerAuthentication::Secure { private_key },
        };

        SHUTDOWN_REQUESTED.store(false, Ordering::SeqCst);
        CLIENT_ID_INCREMENTOR.store(0, Ordering::SeqCst);

        Ok(Self {
            server: Mutex::new(RenetServer::new(ConnectionConfig::default())),
            transport: Mutex::new(NetcodeServerTransport::new(config, socket)?),

            public_addresses,
            private_key,
        })
    }

    pub fn gen_token(&self) -> Result<Vec<u8>, Box<dyn Error>> {
        let now = SystemTime::now().duration_since(UNIX_EPOCH)?;
        let client_id = CLIENT_ID_INCREMENTOR.fetch_add(1, Ordering::Relaxed);

        let token = ConnectToken::generate(
            now, RETRO_PROTOCOL, 30, client_id, 15,
            self.public_addresses.clone(), None, &self.private_key
        )?;

        let mut buf: Vec<u8> = Vec::with_capacity(2048);
        token.write(&mut buf)?;
        Ok(buf.to_vec())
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

                let mut server = instance.server.lock();
                let mut transport = instance.transport.lock();

                transport.update(delta, &mut server)?;
                server.update(delta);

                for client in server.clients_id() {
                    while let Some(msg) = server.receive_message(client, ReliableOrdered) {
                        instance.handle_packet(client, msg.to_vec());
                    }
                }

                let packets: Mutex<Vec<Vec<u8>>> = Mutex::new(Vec::new());
                ConsoleRegistry::foreach(|id, console| {
                    while let Some(pak) = console.retrieve_video_packet() {
                        packets.lock().push([&[PacketType::VideoData as u8][..], &id.to_be_bytes(), &pak].concat());
                    }
                    while let Some(pak) = console.encode_audio_packet() {
                        packets.lock().push([&[PacketType::AudioData as u8][..], &id.to_be_bytes(), &pak].concat());
                    }
                });

                for packet in packets.lock().iter() {
                    for client in server.clients_id() {
                        server.send_message(client, ReliableOrdered, packet.clone());
                    }
                }

                transport.send_packets(&mut server);
                Ok(true)
            }) {
                Ok(true) => {},
                Ok(false) => { break; }
                Err(err) => {
                    error!("Failed serverside packet handling frame: {:?}", err);
                }
            }

            let now = Instant::now();
            if now > next {
                warn!("RetroServer main loop lagging behind!");
                next = now;
                tokio::task::yield_now().await;
            } else {
                tokio::time::sleep(next - now).await;
            }
        }

        Self::with_instance(|instance| {
            instance.server.lock().disconnect_all();

            SHUTDOWN_REQUESTED.store(true, Ordering::Relaxed);
            Ok(())
        }).expect("Failed to shutdown clientside connection");
    }

    fn handle_packet(&self, client: ClientId, mut data: Vec<u8>) {
        if data.is_empty() { return; }
        let packet_type: PacketType = From::from(data[0]);
        data.remove(0);

        match packet_type {
            PacketType::Controls => {
                if data.len() != 8 {
                    warn!("Received invalid control packet from {:?}", client);
                    return;
                }

                let id = i32::from_le_bytes([data[0], data[1], data[2], data[3]]);
                let port = i16::from_le_bytes([data[4], data[5]]);
                let data = i16::from_le_bytes([data[6], data[7]]);

                ConsoleRegistry::with_console(id, |console| {
                    console.submit_input(port, data);
                    Ok(())
                }).unwrap_or_else(|err| warn!("Failed to submit input: {:?}", err));
            }
            _ => {
                warn!("Received invalid packet type (client)")
            }
        }
    }

    async fn video_packing_loop() {
        let mut next = Instant::now();
        let delta = Duration::from_micros(1000000 / 60);

        loop {
            next += delta;

            if SHUTDOWN_REQUESTED.load(Ordering::Relaxed) {
                break;
            }

            tokio::task::block_in_place(|| ConsoleRegistry::foreach(|_, console| {
                console.encode_video_frame();
            }));

            let now = Instant::now();
            if now > next {
                next = now;
                tokio::task::yield_now().await;
            } else {
                tokio::time::sleep(next - now).await;
            }
        }
    }
}
