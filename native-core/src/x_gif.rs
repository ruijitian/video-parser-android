use gif::{Encoder, Frame, Repeat};
use jni::{
    objects::{JIntArray, JObject, JString, JValue},
    sys::jint,
    JNIEnv,
};
use std::{
    error::Error,
    fs::OpenOptions,
    io::{BufWriter, Write},
    panic::{catch_unwind, AssertUnwindSafe},
};

type Result<T> = std::result::Result<T, Box<dyn Error>>;
const MAX_FILE: u64 = 48 * 1024 * 1024;

fn encode(
    env: &mut JNIEnv,
    path: JString,
    width: i32,
    height: i32,
    frames: i32,
    duration: i32,
    pixels: JObject,
) -> Result<()> {
    if !(1..=640).contains(&width)
        || !(1..=640).contains(&height)
        || !(2..=360).contains(&frames)
        || !(frames..=6000).contains(&duration)
    {
        return Err("GIF 画幅、帧数或时长不受支持".into());
    }
    // The caller supplies its private, pre-created temporary file; only it publishes the result.
    let path: String = env.get_string(&path)?.into();
    let file = OpenOptions::new().write(true).truncate(true).open(path)?;
    let mut encoder = Encoder::new(BufWriter::new(&file), width as u16, height as u16, &[])?;
    encoder.set_repeat(Repeat::Infinite)?;
    let n = (width * height) as usize;
    let mut argb = vec![0i32; n];
    let mut rgb = vec![0u8; n * 3];
    for i in 0..frames {
        let arr = JIntArray::from(
            env.call_method(&pixels, "apply", "(I)Ljava/lang/Object;", &[JValue::Int(i)])?
                .l()?,
        );
        if env.get_array_length(&arr)? as usize != n {
            return Err("GIF 帧尺寸不一致".into());
        }
        env.get_int_array_region(&arr, 0, &mut argb)?;
        env.delete_local_ref(arr)?;
        for (&pixel, triple) in argb.iter().zip(rgb.chunks_exact_mut(3)) {
            triple.copy_from_slice(&pixel.to_be_bytes()[1..]);
        }
        let mut frame = Frame::from_rgb_speed(width as u16, height as u16, &rgb, 20);
        frame.delay = (((i + 1) * duration / frames) - (i * duration / frames)) as u16;
        encoder.write_frame(&frame)?;
        if file.metadata()?.len() > MAX_FILE {
            return Err("GIF 超过 48 MiB 限制".into());
        }
    }
    encoder.into_inner()?.flush()?;
    if file.metadata()?.len() > MAX_FILE {
        return Err("GIF 超过 48 MiB 限制".into());
    }
    Ok(())
}

#[no_mangle]
pub extern "system" fn Java_com_example_videoparser_core_RustCore_encodeGif(
    mut env: JNIEnv,
    _this: JObject,
    path: JString,
    width: jint,
    height: jint,
    frames: jint,
    duration: jint,
    pixels: JObject,
) {
    let result = catch_unwind(AssertUnwindSafe(|| {
        encode(&mut env, path, width, height, frames, duration, pixels)
    }));
    let message = match result {
        Ok(Ok(())) => return,
        Ok(Err(err)) => err.to_string(),
        Err(_) => "GIF 编码失败".into(),
    };
    // A cancelled coroutine or failed Android decode must reach its original caller unchanged.
    if matches!(env.exception_check(), Ok(false)) {
        let _ = env.throw_new("java/io/IOException", message);
    }
}
