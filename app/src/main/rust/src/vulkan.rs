//! 一个进程共享设备、着色器和常驻网格。提交、读回和设备释放按顺序执行。
//! 不缓存 Java 引用。设备创建或运行失败必须通知应用，绝不换成软件适配器。
use crate::skins;
use renderer::gpu::{Backend, Channels, Error, GpuSkin, Renderer, Scene};
use std::sync::Mutex;

struct Graphics {
    gpu: Renderer,
    models: [Option<GpuSkin>; skins::COUNT],
}
// 退出与绘制共用一把锁。先让 GPU 完成在途工作，再在驱动退出前释放网格和设备。
static GRAPHICS: Mutex<Option<Result<Graphics, String>>> = Mutex::new(None);

pub(super) fn release() {
    let mut state = GRAPHICS.lock().unwrap_or_else(|e| e.into_inner());
    if let Some(Ok(graphics)) = state.take() {
        graphics
            .gpu
            .device()
            .poll(renderer::gpu::wgpu::Maintain::Wait);
        drop(graphics.models);
        drop(graphics.gpu);
    }
}

fn run<T>(task: impl FnOnce(&mut Graphics) -> Result<T, Error>) -> Result<T, Error> {
    let mut state = GRAPHICS
        .lock()
        .map_err(|_| Error::Device("Vulkan 工作区失效".to_string()))?;
    let graphics = state
        .get_or_insert_with(|| {
            let backend = Backend::Vulkan;
            let instance = backend.instance();
            futures_executor::block_on(Renderer::request(&instance, backend, None))
                .map(|gpu| Graphics {
                    gpu,
                    models: [const { None }; skins::COUNT],
                })
                .map_err(|e| e.to_string())
        })
        .as_mut()
        .map_err(|e| Error::Device(e.clone()))?;
    task(graphics)
}

pub(super) fn draw<T>(
    words: &[u32],
    read: impl FnOnce(&[u32]) -> T,
    channels: Option<Channels<'_>>,
    side: usize,
    flags: i32,
    scale: f32,
) -> Result<([i32; 4], T), Error> {
    run(|state| {
        let (skin, commands) = match words {
            [12, id, pose @ ..] => {
                let slot = state.models.get_mut(*id as usize).ok_or(Error::Commands)?;
                if slot.is_none() {
                    *slot = Some(state.gpu.upload(skins::get(*id).ok_or(Error::Commands)?)?);
                }
                (slot.as_ref(), pose)
            }
            _ => (None, words),
        };
        state.gpu.with_pixels(
            &Scene {
                skin,
                words: commands,
                side,
                outline: flags & 1 != 0,
                contact: flags & 2 != 0,
                scale,
            },
            channels,
            read,
        )
    })
}

pub(super) fn stage(words: &mut [u32], count: usize) -> Result<(), Error> {
    run(|state| state.gpu.read_stage(words, count))
}

pub(super) fn report(env: &mut jni::Env<'_>, err: Error) -> jni::errors::Result<()> {
    if !matches!(err, Error::Commands | Error::InvalidTarget) {
        env.throw_new(
            jni::jni_str!("java/lang/IllegalStateException"),
            jni::strings::JNIString::from(err.to_string()),
        )?;
    }
    Ok(())
}
