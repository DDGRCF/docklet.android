//! Android 只传 JVM 数组。每线程复用缓冲，JNI 读写有长度检查，不保留 Java 引用。
#![forbid(unsafe_code)]
use bytemuck::{cast_slice, cast_slice_mut};
use jni::{
    EnvUnowned,
    errors::{Result, ThrowRuntimeExAndDefault},
    jni_mangle,
    objects::{JBooleanArray, JByteArray, JFloatArray, JIntArray, JObject, Reference},
};
use std::cell::RefCell;

mod skins;
#[cfg(feature = "vulkan")]
mod vulkan;

// 头像生产画幅最大为 384。检查器使用同一画幅，额外读取深度、遮罩和命中编号。
#[derive(Default)]
struct Workspace {
    #[cfg(not(feature = "vulkan"))]
    out: Vec<u32>,
    depth: Vec<f32>,
    mask: Vec<u8>,
    lit: Vec<u8>,
    parts: Vec<u8>,
    commands: Vec<u32>,
    #[cfg(not(feature = "vulkan"))]
    projected: Vec<[u32; 4]>,
    joints: Vec<f32>,
    stage: Vec<u32>,
}

thread_local! {
    static WORK: RefCell<Workspace> = RefCell::default();
}

fn buffer<T: Default + Copy>(v: &mut Vec<T>, n: usize) -> &mut [T] {
    if v.len() < n {
        v.resize(n, T::default());
    }
    &mut v[..n]
}

/// 宿主停止绘制后释放设备。重复调用安全，CPU 后端没有设备需要释放。
#[jni_mangle("dev.ddgrcf.sidekick.motion.NativeAvatar")]
pub fn release<'l>(_: EnvUnowned<'l>, _: JObject<'l>) {
    #[cfg(feature = "vulkan")]
    vulkan::release();
}

/// 批量接收几何指令，返回包围盒和实际要求的通道。错误返回负数。
#[jni_mangle("dev.ddgrcf.sidekick.motion.NativeAvatar")]
pub fn draw<'l>(
    mut jni: EnvUnowned<'l>,
    _: JObject<'l>,
    words: JIntArray<'l>,
    used: i32,
    side: i32,
    flags: i32,
    scale: f32,
    pixels: JIntArray<'l>,
    depth: JFloatArray<'l>,
    mask: JBooleanArray<'l>,
    parts: JByteArray<'l>,
) -> i64 {
    jni.with_env(|env| -> Result<i64> {
        if !(32..=384).contains(&side) || !(0..=4_194_304).contains(&used) || flags & !3 != 0 {
            return Ok(-1);
        }
        let side = side as usize;
        let n = side * side;
        let used = used as usize;
        if used > words.len(env)?
            || pixels.len(env)? < n
            || (!depth.is_null() && depth.len(env)? < n)
            || (!mask.is_null() && mask.len(env)? < n)
            || (!parts.is_null() && parts.len(env)? < n)
        {
            return Ok(-1);
        }
        WORK.with_borrow_mut(|w| {
            let commands = buffer(&mut w.commands, used);
            words.get_region(env, 0, cast_slice_mut(commands))?;
            #[cfg(not(feature = "vulkan"))]
            let bounds = {
                let frame = renderer::Frame {
                    side,
                    out: buffer(&mut w.out, n),
                    depth: buffer(&mut w.depth, n),
                    mask: buffer(&mut w.mask, n),
                    lit: buffer(&mut w.lit, n),
                    parts: (!parts.is_null()).then(|| buffer(&mut w.parts, n)),
                };
                let outline = flags & 1 != 0;
                let contact = flags & 2 != 0;
                match &*commands {
                    [12, index, pose @ ..] => skins::get(*index).and_then(|skin| {
                        skin.render(frame, pose, &mut w.projected, outline, contact, scale)
                    }),
                    _ => renderer::render(frame, commands, outline, contact, scale),
                }
            };
            #[cfg(feature = "vulkan")]
            let bounds = {
                let details =
                    (!depth.is_null() || !mask.is_null() || !parts.is_null()).then(|| {
                        renderer::gpu::Channels {
                            depth: buffer(&mut w.depth, n),
                            mask: buffer(&mut w.mask, n),
                            lit: buffer(&mut w.lit, n),
                            parts: (!parts.is_null()).then(|| buffer(&mut w.parts, n)),
                        }
                    });
                let read = |rgba: &[u32]| pixels.set_region(env, 0, cast_slice(rgba));
                match vulkan::draw(commands, read, details, side, flags, scale) {
                    Ok((bounds, copied)) => {
                        copied?;
                        Some(bounds)
                    }
                    Err(e) => {
                        vulkan::report(env, e)?;
                        return Ok(-1);
                    }
                }
            };
            let Some([l, t, r, b]) = bounds else {
                return Ok(-1);
            };
            if !mask.is_null() {
                let Ok(bits) = bytemuck::checked::try_cast_slice(&w.mask[..n]) else {
                    return Ok(-1);
                };
                mask.set_region(env, 0, bits)?;
            }
            if !depth.is_null() {
                depth.set_region(env, 0, &w.depth[..n])?;
            }
            if !parts.is_null() {
                parts.set_region(env, 0, cast_slice(&w.parts[..n]))?;
            }
            #[cfg(not(feature = "vulkan"))]
            pixels.set_region(env, 0, cast_slice(&w.out[..n]))?;
            Ok(l as i64 | (t as i64) << 16 | (r as i64) << 32 | (b as i64) << 48)
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// 逐条骨架链原地更新，输入及输出的单位均为单精度浮点数。
#[jni_mangle("dev.ddgrcf.sidekick.motion.NativeAvatar")]
pub fn solve<'l>(
    mut jni: EnvUnowned<'l>,
    _: JObject<'l>,
    op: i32,
    data: JFloatArray<'l>,
    count: i32,
) -> bool {
    jni.with_env(|env| -> Result<bool> {
        if !(1..=65536).contains(&count) || count as usize > data.len(env)? {
            return Ok(false);
        }
        WORK.with_borrow_mut(|w| {
            let joints = buffer(&mut w.joints, count as usize);
            data.get_region(env, 0, joints)?;
            if !renderer::solve(op, joints) {
                return Ok(false);
            }
            data.set_region(env, 0, joints)?;
            Ok(true)
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// 合成圆台。仅从 JVM 读取背景、角色及命令区，画面单独写回。
#[jni_mangle("dev.ddgrcf.sidekick.motion.NativeAvatar")]
pub fn stage<'l>(
    mut jni: EnvUnowned<'l>,
    _: JObject<'l>,
    source: JIntArray<'l>,
    count: i32,
    pixels: JIntArray<'l>,
) -> bool {
    jni.with_env(|env| -> Result<bool> {
        let n = pixels.len(env)?;
        let size = source.len(env)?;
        if !(6..=31).contains(&count) || n == 0 || size < n + count as usize || size > 1_048_576 {
            return Ok(false);
        }
        WORK.with_borrow_mut(|w| {
            let words = buffer(&mut w.stage, size);
            source.get_region(env, n as i32, cast_slice_mut(&mut words[n..]))?;
            let offset = size - count as usize;
            if words[offset].checked_mul(words[offset + 1]) != Some(n as u32) {
                return Ok(false);
            }
            #[cfg(not(feature = "vulkan"))]
            if !renderer::render_stage(words, count as usize) {
                return Ok(false);
            }
            #[cfg(feature = "vulkan")]
            if let Err(e) = vulkan::stage(words, count as usize) {
                vulkan::report(env, e)?;
                return Ok(false);
            }
            pixels.set_region(env, 0, cast_slice(&words[..n]))?;
            Ok(true)
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
