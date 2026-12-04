use std::env;
use std::fs;
use std::io::{BufRead, BufReader};
use std::os::unix::fs::symlink;
use std::path::Path;
use std::process::{Command, Stdio};
use std::sync::mpsc;
use std::thread;

use android_logger::Config;
use jni::objects::{JObject, JString, JValue};
use jni::sys::{jboolean, jobjectArray, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use log::{error, info, LevelFilter};

const K_HOME: &str = "/data/data/moe.nnka.nethunter/";
const K_LIBEXEC: &str = "/data/data/moe.nnka.nethunter/libexec";
const K_ROOTFS: &str = "/data/data/moe.nnka.nethunter/kali-nethunter-rootfs-minimal-arm64.tar.xz";
const K_ROOTFS_DIR: &str = "/data/data/moe.nnka.nethunter/kali-arm64";
const K_TMP_DIR: &str = "/data/data/moe.nnka.nethunter/tmp";
const K_LINKER64: &str = "/system/bin/linker64";

fn init_logger() {
    android_logger::init_once(
        Config::default()
            .with_max_level(LevelFilter::Info)
            .with_tag("DynamicLoader"),
    );
}

fn to_rust_string(env: &mut JNIEnv, s: &JString) -> Option<String> {
    if s.is_null() {
        return None;
    }
    env.get_string(s)
        .ok()
        .map(|js| js.to_string_lossy().into_owned())
        .filter(|str_val| !str_val.is_empty())
}

fn to_jstring_array(env: &mut JNIEnv, items: &[String]) -> jobjectArray {
    let str_cls = env.find_class("java/lang/String").unwrap();
    let empty = env.new_string("").unwrap();
    let arr = env.new_object_array(items.len() as i32, str_cls, empty).unwrap();
    for (i, item) in items.iter().enumerate() {
        if let Ok(js) = env.new_string(item) {
            let _ = env.set_object_array_element(&arr, i as i32, js);
        }
    }
    arr.into_raw()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_moe_nnka_nethunter_DynamicLoader_setupXZ(
    mut env: JNIEnv,
    _thiz: JObject,
    path: JString,
) -> jboolean {
    init_logger();

    let Some(base) = to_rust_string(&mut env, &path) else {
        return JNI_FALSE;
    };

    if let Err(e) = fs::create_dir_all(K_LIBEXEC) {
        error!("setupXZ: mkdir failed ({})", e);
        return JNI_FALSE;
    }

    let src = format!("{}/libxz.so", base);
    let dst = format!("{}/xz", K_LIBEXEC);
    let _ = fs::remove_file(&dst);

    if let Err(e) = symlink(&src, &dst) {
        error!("setupXZ: symlink failed ({})", e);
        return JNI_FALSE;
    }

    JNI_TRUE
}

fn fix_kali_network() {
    let etc_dir = Path::new(K_ROOTFS_DIR).join("etc");
    if !etc_dir.exists() {
        return;
    }

    let resolv = etc_dir.join("resolv.conf");
    let _ = fs::remove_file(&resolv);
    if let Err(e) = fs::write(&resolv, "nameserver 1.1.1.1\nnameserver 8.8.8.8\n") {
        error!("fix_kali_network: gagal tulis resolv.conf ({})", e);
    }

    let hosts = etc_dir.join("hosts");
    if !hosts.exists() {
        let _ = fs::write(&hosts, "127.0.0.1 localhost\n::1 localhost\n");
    }
    let apt_conf_dir = etc_dir.join("apt/apt.conf.d");
    if apt_conf_dir.exists() {
        let _ = fs::write(
            apt_conf_dir.join("99nethunter"),
            "APT::Sandbox::User \"root\";\n",
        );
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_moe_nnka_nethunter_DynamicLoader_extractKali(
    mut env: JNIEnv,
    thiz: JObject,
    path: JString,
) -> jboolean {
    init_logger();

    let Some(base) = to_rust_string(&mut env, &path) else {
        return JNI_FALSE;
    };

    let tar_path = format!("{}/libtar.so", base);
    let cur_path = env::var("PATH").unwrap_or_else(|_| "/system/bin:/system/xbin".to_string());
    let new_path = format!("{}:{}", K_LIBEXEC, cur_path);

    let mut child = match Command::new(K_LINKER64)
        .args([&tar_path, "-xvf", K_ROOTFS])
        .current_dir(Path::new(K_HOME))
        .env("HOME", K_HOME)
        .env("PATH", new_path)
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .spawn()
    {
        Ok(c) => c,
        Err(e) => {
            error!("extractKali: spawn failed ({})", e);
            return JNI_FALSE;
        }
    };

    let (tx, rx) = mpsc::channel::<String>();

    if let Some(stdout) = child.stdout.take() {
        let tx_out = tx.clone();
        thread::spawn(move || {
            for line in BufReader::new(stdout).lines().map_while(Result::ok) {
                let _ = tx_out.send(line);
            }
        });
    }

    if let Some(stderr) = child.stderr.take() {
        let tx_err = tx.clone();
        thread::spawn(move || {
            for line in BufReader::new(stderr).lines().map_while(Result::ok) {
                let _ = tx_err.send(line);
            }
        });
    }

    drop(tx);

    let emit_log = |env: &mut JNIEnv, line: &str| {
            info!("{}", line);
            let _ = env.with_local_frame(8, |env| -> jni::errors::Result<()> {
                let jline = env.new_string(line)?;
                env.call_method(
                    &thiz,
                    "onExtractLog",
                    "(Ljava/lang/String;)V",
                    &[JValue::Object(&jline)],
                )?;
                Ok(())
            });
        };

        for banner in [
                "┌──────────────────────────────────┐",
                "│  KALI NETHUNTER · ROOTLESS       │",
                "│  ──────────────────────────────  │",
                "│  Dev : @itsnnka                  │",
                "│  Arch: arm64 (aarch64)           │",
                "└──────────────────────────────────┘",
                "[*] Extracting rootfs...",
            ] {
                emit_log(&mut env, banner);
            }

        let mut reached_run = false;
        for line in rx {
            if line.contains("kali-arm64/run") {
                reached_run = true;
            }
            emit_log(&mut env, &line);
        }

        match child.wait() {
            Ok(status) => {
                let code = status.code().unwrap_or(-1);
                let ok = status.success() || reached_run;
                if ok {
                    fix_kali_network();
                }
                info!("extractKali: exit={} reachedRun={} ok={}", code, reached_run, ok);
                if ok { JNI_TRUE } else { JNI_FALSE }
            }
            Err(e) => {
                error!("extractKali: wait failed ({})", e);
                JNI_FALSE
            }
        }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_moe_nnka_nethunter_DynamicLoader_uninstallKali(
    _env: JNIEnv,
    _thiz: JObject,
) -> jboolean {
    init_logger();

    match Command::new("/system/bin/rm")
        .args(["-rf", K_ROOTFS_DIR, K_ROOTFS])
        .status()
    {
        Ok(status) if status.success() => JNI_TRUE,
        _ => JNI_FALSE,
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_moe_nnka_nethunter_DynamicLoader_getRuntimeArgs(
    mut env: JNIEnv,
    _thiz: JObject,
    path: JString,
) -> jobjectArray {
    let base = to_rust_string(&mut env, &path).unwrap_or_default();
    let args = vec![
        format!("{}/libpruntime.so", base),
        "--link2symlink".to_string(),
        format!("--rootfs={}", K_ROOTFS_DIR),
        "--bind=/dev".to_string(),
        "--bind=/proc".to_string(),
        "--bind=/sys".to_string(),
        "-0".to_string(),
        "-w".to_string(),
        "/root".to_string(),
        "/bin/bash".to_string(),
        "--login".to_string(),
    ];
    to_jstring_array(&mut env, &args)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_moe_nnka_nethunter_DynamicLoader_getPruntimeEnv(
    mut env: JNIEnv,
    _thiz: JObject,
    path: JString,
) -> jobjectArray {
    let base = to_rust_string(&mut env, &path).unwrap_or_default();
    let _ = fs::create_dir_all(K_TMP_DIR);

    let envs = vec![
        "HOME=/root".to_string(),
        "TERM=xterm-256color".to_string(),
        "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin".to_string(),
        format!("PROOT_TMP_DIR={}", K_TMP_DIR),
        format!("PROOT_LOADER={}/libloader.so", base),
        format!("LD_LIBRARY_PATH={}", base),
    ];
    to_jstring_array(&mut env, &envs)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_moe_nnka_nethunter_DynamicLoader_getKaliVersion(
    mut env: JNIEnv,
    _thiz: JObject,
) -> jobjectArray {
    let root = Path::new(K_ROOTFS_DIR);
    let content = fs::read_to_string(root.join("etc/os-release"))
        .or_else(|_| fs::read_to_string(root.join("usr/lib/os-release")))
        .unwrap_or_default();

    let mut version_id = String::new();
    let mut name = String::new();
    let mut pretty_name = String::new();
    let mut version = String::new();

    for line in content.lines() {
        let line = line.trim();
        if let Some(v) = line.strip_prefix("VERSION_ID=") {
            version_id = v.trim_matches('"').to_string();
        } else if let Some(v) = line.strip_prefix("NAME=") {
            name = v.trim_matches('"').to_string();
        } else if let Some(v) = line.strip_prefix("PRETTY_NAME=") {
            pretty_name = v.trim_matches('"').to_string();
        } else if let Some(v) = line.strip_prefix("VERSION=") {
            version = v.trim_matches('"').to_string();
        }
    }

    let id_name = if !version_id.is_empty() && !name.is_empty() {
        format!("{}-{}", version_id, name)
    } else if !version_id.is_empty() {
        version_id
    } else {
        "Unknown".to_string()
    };

    let items = [
        id_name,
        if pretty_name.is_empty() { "Unknown".to_string() } else { pretty_name },
        if version.is_empty() { "Unknown".to_string() } else { version },
    ];

    to_jstring_array(&mut env, &items)
}