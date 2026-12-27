//! 索引对应 RoomModels.sprites 的组内顺序。APK 中的九个资源在进程内按需注册。
use bytemuck::cast_slice_mut;
use jni::{
    EnvUnowned,
    errors::{Result, ThrowRuntimeExAndDefault},
    jni_mangle,
    objects::{JByteArray, JObject},
};
use renderer::Skin;
use std::sync::OnceLock;

pub(super) const COUNT: usize = 9;
static SKINS: [OnceLock<Skin>; COUNT] = [const { OnceLock::new() }; COUNT];

pub(super) fn get(index: u32) -> Option<&'static Skin> {
    SKINS.get(index as usize)?.get()
}

#[jni_mangle("dev.ddgrcf.sidekick.motion.NativeAvatar")]
pub fn bind<'l>(
    mut jni: EnvUnowned<'l>,
    _: JObject<'l>,
    index: i32,
    bones: i32,
    bytes: JByteArray<'l>,
    offset: i32,
) -> bool {
    jni.with_env(|env| -> Result<bool> {
        let Some(slot) = SKINS.get(index as usize) else {
            return Ok(false);
        };
        let Some(size) = bytes.len(env)?.checked_sub(offset as usize) else {
            return Ok(false);
        };
        if !(1..=128).contains(&bones) || !(1..=1_048_576).contains(&size) {
            return Ok(false);
        }
        let mut raw = vec![0u8; size];
        bytes.get_region(env, offset, cast_slice_mut(&mut raw))?;
        let Some(skin) = Skin::decode(bones as u8, &raw) else {
            return Ok(false);
        };
        // 并发初始化或类加载器重建时，只接受完全相同的重复注册。
        Ok(match slot.set(skin) {
            Ok(()) => true,
            Err(skin) => slot.get() == Some(&skin),
        })
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
