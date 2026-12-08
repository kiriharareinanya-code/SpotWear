use std::path::PathBuf;
use std::sync::{Arc, Mutex, OnceLock};

use android_logger::Config;
use jni::objects::{GlobalRef, JObject, JString, JValue};
use jni::sys::{jboolean, jlong};
use jni::{Executor, JNIEnv};
use librespot_core::authentication::Credentials;
use librespot_core::config::SessionConfig;
use librespot_core::session::Session;
use librespot_core::SpotifyUri;
use librespot_playback::audio_backend::{Sink, SinkError, SinkResult};
use librespot_playback::config::PlayerConfig;
use librespot_playback::convert::Converter;
use librespot_playback::decoder::AudioPacket;
use librespot_playback::mixer::NoOpVolume;
use librespot_playback::player::{Player, PlayerEvent};
use log::{debug, error, info, warn, LevelFilter};
use tokio::runtime::Runtime;
use tokio::task::JoinHandle;

#[derive(Clone)]
struct BridgeHandle {
    executor: Executor,
    bridge_ref: Arc<GlobalRef>,
}

impl BridgeHandle {
    fn call_void(&self, method: &str) {
        let res: jni::errors::Result<()> = self.executor.with_attached(|env| {
            let result = env.call_method(self.bridge_ref.as_obj(), method, "()V", &[]);
            clear_if_exception(env);
            result.map(|_| ())
        });
        if let Err(e) = res {
            error!("JNI call {method}()V failed: {e}");
        }
    }

    fn call_pcm(&self, pcm: &[u8]) -> Result<(), jni::errors::Error> {
        self.executor.with_attached(|env| {
            let arr = env.byte_array_from_slice(pcm)?;
            let arr_obj: JObject = arr.into();
            let result = env.call_method(
                self.bridge_ref.as_obj(),
                "onPcmData",
                "([B)V",
                &[JValue::Object(&arr_obj)],
            );
            clear_if_exception(env);
            result.map(|_| ())
        })
    }

    fn call_error(&self, message: &str) {
        let res: jni::errors::Result<()> = self.executor.with_attached(|env| {
            let jmsg = env.new_string(message)?;
            let jmsg_obj: JObject = jmsg.into();
            let result = env.call_method(
                self.bridge_ref.as_obj(),
                "onError",
                "(Ljava/lang/String;)V",
                &[JValue::Object(&jmsg_obj)],
            );
            clear_if_exception(env);
            result.map(|_| ())
        });
        if let Err(e) = res {
            error!("JNI call onError failed: {e}");
        }
    }

    fn call_player_event(
        &self,
        event_type: &str,
        track_id: &str,
        position_ms: i64,
        duration_ms: i64,
    ) {
        let res: jni::errors::Result<()> = self.executor.with_attached(|env| {
            let jtype = env.new_string(event_type)?;
            let jtrack = env.new_string(track_id)?;
            let jtype_obj: JObject = jtype.into();
            let jtrack_obj: JObject = jtrack.into();
            let result = env.call_method(
                self.bridge_ref.as_obj(),
                "onPlayerEvent",
                "(Ljava/lang/String;Ljava/lang/String;JJ)V",
                &[
                    JValue::Object(&jtype_obj),
                    JValue::Object(&jtrack_obj),
                    JValue::Long(position_ms),
                    JValue::Long(duration_ms),
                ],
            );
            clear_if_exception(env);
            result.map(|_| ())
        });
        if let Err(e) = res {
            error!("JNI call onPlayerEvent({event_type}) failed: {e}");
        }
    }
}

fn clear_if_exception(env: &mut JNIEnv) {
    if let Ok(true) = env.exception_check() {
        let _ = env.exception_describe();
        let _ = env.exception_clear();
    }
}

struct EngineState {
    runtime: Arc<Runtime>,
    bridge: BridgeHandle,
    session: Option<Session>,
    player: Option<Arc<Player>>,
    event_task: Option<JoinHandle<()>>,
    connection_gen: u64,
}

static ENGINE_STATE: OnceLock<Mutex<EngineState>> = OnceLock::new();

struct AndroidAudioTrackSink {
    bridge: BridgeHandle,
    pcm_buffer: Vec<u8>,
    first_chunk_logged: bool,
}

impl AndroidAudioTrackSink {
    fn new(bridge: BridgeHandle) -> Self {
        Self {
            bridge,
            pcm_buffer: Vec::with_capacity(8192),
            first_chunk_logged: false,
        }
    }

    fn deliver_pcm(&mut self, bytes: &[u8]) -> SinkResult<()> {
        self.bridge
            .call_pcm(bytes)
            .map_err(|e| SinkError::OnWrite(format!("JNI onPcmData failed: {e}")))?;
        if !self.first_chunk_logged {
            self.first_chunk_logged = true;
            info!("First PCM chunk delivered to AudioTrack ({} bytes)", bytes.len());
        }
        Ok(())
    }
}

impl Sink for AndroidAudioTrackSink {
    fn start(&mut self) -> SinkResult<()> {
        info!("AndroidAudioTrackSink::start");
        self.first_chunk_logged = false;
        self.bridge.call_void("onSinkStart");
        Ok(())
    }

    fn stop(&mut self) -> SinkResult<()> {
        info!("AndroidAudioTrackSink::stop");
        self.bridge.call_void("onSinkStop");
        Ok(())
    }

    fn write(&mut self, packet: AudioPacket, converter: &mut Converter) -> SinkResult<()> {
        match packet {
            AudioPacket::Samples(samples) => {
                if samples.is_empty() {
                    return Ok(());
                }
                let s16_samples = converter.f64_to_s16(&samples);
                self.pcm_buffer.clear();
                self.pcm_buffer.reserve(s16_samples.len() * 2);
                for sample in s16_samples {
                    self.pcm_buffer.extend_from_slice(&sample.to_le_bytes());
                }
                let byte_len = self.pcm_buffer.len();
                self.bridge
                    .call_pcm(&self.pcm_buffer)
                    .map_err(|e| SinkError::OnWrite(format!("JNI onPcmData failed: {e}")))?;
                if !self.first_chunk_logged {
                    self.first_chunk_logged = true;
                    info!("First PCM chunk delivered to AudioTrack ({byte_len} bytes)");
                }
                Ok(())
            }
            AudioPacket::Raw(raw) => {
                if raw.is_empty() {
                    return Ok(());
                }
                self.deliver_pcm(&raw)
            }
        }
    }
}

fn spawn_event_listener(
    runtime: &Runtime,
    player: &Player,
    bridge: BridgeHandle,
) -> JoinHandle<()> {
    let mut channel = player.get_player_event_channel();
    runtime.spawn(async move {
        let mut current_track_uri = String::new();
        let mut current_duration_ms: i64 = 0;

        while let Some(event) = channel.recv().await {
            match event {
                PlayerEvent::TrackChanged { audio_item } => {
                    current_track_uri = audio_item.uri.clone();
                    current_duration_ms = audio_item.duration_ms as i64;
                    debug!(
                        "TrackChanged: uri={}, duration_ms={}",
                        current_track_uri, current_duration_ms
                    );
                }
                PlayerEvent::Loading {
                    track_id,
                    position_ms,
                    ..
                } => {
                    let uri = track_id.to_uri().unwrap_or_default();
                    let dur = if uri == current_track_uri {
                        current_duration_ms
                    } else {
                        0
                    };
                    bridge.call_player_event("LOADING", &uri, position_ms as i64, dur);
                }
                PlayerEvent::Playing {
                    track_id,
                    position_ms,
                    ..
                } => {
                    let uri = track_id.to_uri().unwrap_or_default();
                    let dur = if uri == current_track_uri {
                        current_duration_ms
                    } else {
                        0
                    };
                    bridge.call_player_event("PLAYING", &uri, position_ms as i64, dur);
                }
                PlayerEvent::Paused {
                    track_id,
                    position_ms,
                    ..
                } => {
                    let uri = track_id.to_uri().unwrap_or_default();
                    let dur = if uri == current_track_uri {
                        current_duration_ms
                    } else {
                        0
                    };
                    bridge.call_player_event("PAUSED", &uri, position_ms as i64, dur);
                }
                PlayerEvent::Stopped { track_id, .. } => {
                    let uri = track_id.to_uri().unwrap_or_default();
                    let dur = if uri == current_track_uri {
                        current_duration_ms
                    } else {
                        0
                    };
                    bridge.call_player_event("STOPPED", &uri, 0, dur);
                }
                PlayerEvent::EndOfTrack { track_id, .. } => {
                    let uri = track_id.to_uri().unwrap_or_default();
                    let dur = if uri == current_track_uri {
                        current_duration_ms
                    } else {
                        0
                    };
                    bridge.call_player_event("END_OF_TRACK", &uri, dur, dur);
                }
                PlayerEvent::Unavailable { track_id, .. } => {
                    let uri = track_id.to_uri().unwrap_or_default();
                    warn!("Track unavailable: {uri}");
                    bridge.call_player_event("UNAVAILABLE", &uri, 0, 0);
                }
                _ => {}
            }
        }
        debug!("Player event listener exiting");
    })
}

fn teardown_session_async(
    runtime: &Runtime,
    player: Option<Arc<Player>>,
    session: Option<Session>,
    event_task: Option<JoinHandle<()>>,
) {
    if let Some(task) = event_task {
        task.abort();
    }
    if let Some(p) = player {
        p.stop();
        runtime.spawn_blocking(move || {
            drop(p);
        });
    }
    if let Some(s) = session {
        s.shutdown();
    }
}

fn resolve_writable_cache_dir() -> PathBuf {
    #[cfg(target_os = "android")]
    {
        use std::os::unix::fs::MetadataExt;

        let pkg = std::fs::read("/proc/self/cmdline")
            .ok()
            .and_then(|bytes| {
                let raw = bytes.split(|&b| b == 0).next()?;
                let s = std::str::from_utf8(raw).ok()?.trim();
                let base = s.split(':').next()?.trim();
                if base.is_empty() {
                    None
                } else {
                    Some(base.to_string())
                }
            })
            .unwrap_or_else(|| "com.spotwear.app".to_string());

        let user_id = std::fs::metadata("/proc/self")
            .map(|m| m.uid() / 100_000)
            .unwrap_or(0);

        let candidates = [
            PathBuf::from(format!("/data/user/{user_id}/{pkg}/cache/spotwear_tmp")),
            PathBuf::from(format!("/data/data/{pkg}/cache/spotwear_tmp")),
            PathBuf::from(format!("/data/user/{user_id}/{pkg}/cache")),
            PathBuf::from(format!("/data/data/{pkg}/cache")),
        ];

        for candidate in candidates {
            if std::fs::create_dir_all(&candidate).is_ok() {
                let probe = candidate.join(".probe");
                if std::fs::write(&probe, b"ok").is_ok() {
                    let _ = std::fs::remove_file(&probe);
                    return candidate;
                }
            }
        }
    }

    std::env::temp_dir()
}

#[no_mangle]
pub extern "system" fn Java_com_spotwear_app_audio_LibrespotNativeBridge_nativeInit(
    env: JNIEnv,
    thiz: JObject,
) {
    android_logger::init_once(
        Config::default()
            .with_max_level(LevelFilter::Info)
            .with_tag("SpotWearAudio"),
    );

    let cache_dir = resolve_writable_cache_dir();
    std::env::set_var("TMPDIR", &cache_dir);
    info!("Resolved writable cache tmp_dir: {}", cache_dir.display());

    let vm = match env.get_java_vm() {
        Ok(vm) => Arc::new(vm),
        Err(e) => {
            error!("Failed to get JavaVM: {e}");
            return;
        }
    };

    let global_ref = match env.new_global_ref(thiz) {
        Ok(r) => Arc::new(r),
        Err(e) => {
            error!("Failed to create GlobalRef for LibrespotNativeBridge: {e}");
            return;
        }
    };

    let bridge = BridgeHandle {
        executor: Executor::new(vm),
        bridge_ref: global_ref,
    };

    if let Some(lock) = ENGINE_STATE.get() {
        if let Ok(mut state) = lock.lock() {
            state.bridge = bridge;
            info!("Librespot native bridge re-initialized");
        }
        return;
    }

    let runtime = match tokio::runtime::Builder::new_multi_thread()
        .enable_all()
        .build()
    {
        Ok(rt) => Arc::new(rt),
        Err(e) => {
            error!("Failed to create Tokio runtime: {e}");
            bridge.call_error(&format!("Failed to create Tokio runtime: {e}"));
            return;
        }
    };

    let state = EngineState {
        runtime,
        bridge,
        session: None,
        player: None,
        event_task: None,
        connection_gen: 0,
    };

    let _ = ENGINE_STATE.set(Mutex::new(state));
    info!("Librespot native engine initialized");
}

#[no_mangle]
pub extern "system" fn Java_com_spotwear_app_audio_LibrespotNativeBridge_nativeConnect(
    mut env: JNIEnv,
    _thiz: JObject,
    access_token: JString,
) {
    let token: String = match env.get_string(&access_token) {
        Ok(s) => s.into(),
        Err(e) => {
            error!("Failed to read access_token JString: {e}");
            return;
        }
    };

    let Some(lock) = ENGINE_STATE.get() else {
        error!("nativeConnect called before nativeInit");
        return;
    };

    let (runtime, bridge, gen_id, old_player, old_session, old_task) = {
        let Ok(mut state) = lock.lock() else {
            error!("EngineState mutex poisoned");
            return;
        };
        state.connection_gen = state.connection_gen.wrapping_add(1);
        (
            state.runtime.clone(),
            state.bridge.clone(),
            state.connection_gen,
            state.player.take(),
            state.session.take(),
            state.event_task.take(),
        )
    };

    teardown_session_async(&runtime, old_player, old_session, old_task);

    if token.trim().is_empty() {
        bridge.call_error("Empty Spotify access token");
        return;
    }

    info!("Connecting librespot session (gen={gen_id})");
    let runtime_for_task = runtime.clone();
    runtime.spawn(async move {
        let cache_dir = resolve_writable_cache_dir();
        let mut session_config = SessionConfig::default();
        session_config.client_id = "65b708073fc0480ea92a077233ca87bd".to_string();
        session_config.tmp_dir = cache_dir;
        let session = Session::new(session_config, None);
        let token_for_login5 = token.clone();
        let credentials = Credentials::with_access_token(token);

        match session.connect(credentials, false).await {
            Ok(()) => {
                session.login5().set_auth_token(token_for_login5, 3500);
                info!("Seeded login5 auth token from OAuth access token");
                let sink_bridge = bridge.clone();
                let player = Player::new(
                    PlayerConfig::default(),
                    session.clone(),
                    Box::new(NoOpVolume),
                    move || Box::new(AndroidAudioTrackSink::new(sink_bridge)),
                );
                let event_task =
                    spawn_event_listener(&runtime_for_task, &player, bridge.clone());

                let mut active = false;
                if let Some(lock) = ENGINE_STATE.get() {
                    if let Ok(mut state) = lock.lock() {
                        if state.connection_gen == gen_id {
                            state.session = Some(session.clone());
                            state.player = Some(player.clone());
                            state.event_task = Some(event_task);
                            active = true;
                        } else {
                            // Superseded by a newer connect or disconnect call.
                            teardown_session_async(
                                &runtime_for_task,
                                Some(player),
                                Some(session),
                                Some(event_task),
                            );
                        }
                    }
                }

                if active {
                    info!("Librespot session connected (gen={gen_id})");
                    bridge.call_void("onConnected");
                }
            }
            Err(e) => {
                error!("Librespot session connect failed: {e}");
                session.shutdown();
                bridge.call_error(&format!("{e}"));
            }
        }
    });
}

#[no_mangle]
pub extern "system" fn Java_com_spotwear_app_audio_LibrespotNativeBridge_nativeLoadAndPlay(
    mut env: JNIEnv,
    _thiz: JObject,
    track_uri: JString,
    position_ms: jlong,
    start_playing: jboolean,
) {
    let uri_str: String = match env.get_string(&track_uri) {
        Ok(s) => s.into(),
        Err(e) => {
            error!("Failed to read track_uri JString: {e}");
            return;
        }
    };

    let (bridge, player) = {
        let Some(lock) = ENGINE_STATE.get() else {
            error!("nativeLoadAndPlay called before nativeInit");
            return;
        };
        let Ok(state) = lock.lock() else {
            error!("EngineState mutex poisoned");
            return;
        };
        (state.bridge.clone(), state.player.clone())
    };

    let Some(player) = player else {
        warn!("nativeLoadAndPlay called with no active player");
        bridge.call_error("Audio session not connected");
        return;
    };

    let uri = match SpotifyUri::from_uri(&uri_str) {
        Ok(u) => u,
        Err(e) => {
            error!("Invalid Spotify URI '{uri_str}': {e}");
            bridge.call_error(&format!("Invalid track URI: {e}"));
            return;
        }
    };

    let pos = position_ms.clamp(0, u32::MAX as i64) as u32;
    let play_now = start_playing != 0;
    info!("nativeLoadAndPlay: uri={uri_str}, pos_ms={pos}, play={play_now}");
    player.load(uri, play_now, pos);
}

#[no_mangle]
pub extern "system" fn Java_com_spotwear_app_audio_LibrespotNativeBridge_nativePlay(
    _env: JNIEnv,
    _thiz: JObject,
) {
    if let Some(player) = get_active_player() {
        info!("nativePlay");
        player.play();
    } else {
        warn!("nativePlay called with no active player");
    }
}

#[no_mangle]
pub extern "system" fn Java_com_spotwear_app_audio_LibrespotNativeBridge_nativePause(
    _env: JNIEnv,
    _thiz: JObject,
) {
    if let Some(player) = get_active_player() {
        info!("nativePause");
        player.pause();
    } else {
        warn!("nativePause called with no active player");
    }
}

#[no_mangle]
pub extern "system" fn Java_com_spotwear_app_audio_LibrespotNativeBridge_nativeSeek(
    _env: JNIEnv,
    _thiz: JObject,
    position_ms: jlong,
) {
    if let Some(player) = get_active_player() {
        let pos = position_ms.clamp(0, u32::MAX as i64) as u32;
        info!("nativeSeek: pos_ms={pos}");
        player.seek(pos);
    } else {
        warn!("nativeSeek called with no active player");
    }
}

#[no_mangle]
pub extern "system" fn Java_com_spotwear_app_audio_LibrespotNativeBridge_nativeStop(
    _env: JNIEnv,
    _thiz: JObject,
) {
    if let Some(player) = get_active_player() {
        info!("nativeStop");
        player.stop();
    } else {
        warn!("nativeStop called with no active player");
    }
}

#[no_mangle]
pub extern "system" fn Java_com_spotwear_app_audio_LibrespotNativeBridge_nativeDisconnect(
    _env: JNIEnv,
    _thiz: JObject,
) {
    let Some(lock) = ENGINE_STATE.get() else {
        return;
    };
    let (runtime, old_player, old_session, old_task) = {
        let Ok(mut state) = lock.lock() else {
            return;
        };
        state.connection_gen = state.connection_gen.wrapping_add(1);
        (
            state.runtime.clone(),
            state.player.take(),
            state.session.take(),
            state.event_task.take(),
        )
    };
    info!("nativeDisconnect");
    teardown_session_async(&runtime, old_player, old_session, old_task);
}

fn get_active_player() -> Option<Arc<Player>> {
    let lock = ENGINE_STATE.get()?;
    let state = lock.lock().ok()?;
    state.player.clone()
}
