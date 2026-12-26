mod bilibili;
mod douyin;
mod douyin_profile;
mod links;
mod model;
mod motion_photo;
mod mp4;
mod pixiv;
mod x;
mod x_gif;

use jni::{
    objects::{JByteArray, JObject, JString},
    sys::{jlong, jlongArray, jstring},
    JNIEnv,
};
use serde_json::Value;
use std::{
    panic::{catch_unwind, AssertUnwindSafe},
    ptr,
};

pub fn transform(operation: &str, input: &str, context: &str) -> Option<String> {
    if input.len() > 5 * 1024 * 1024 || context.len() > 4096 {
        return None;
    }
    let parsed_context = || serde_json::from_str(context).unwrap_or(Value::Null);
    match operation {
        "version" => Some(env!("CARGO_PKG_VERSION").into()),
        "link" => model::encode(links::parse_link(input)),
        "url" => links::checked_url(input, context),
        "item" => model::encode(douyin::extract_item(input)?),
        "images" => model::encode(douyin::images(&serde_json::from_str::<Value>(input).ok()?)),
        "douyin" => model::encode(douyin::extract(input, &parsed_context())?),
        "douyinProfile" => douyin_profile::parse(input, context),
        "merge" => douyin::merged_json(input),
        "ratios" => model::encode(douyin::probe_ratios(input, context)),
        "biliView" => bilibili::view(input),
        "biliPlay" => bilibili::play(input, &parsed_context()),
        "xMedia" => x::parse(input, &parsed_context()),
        "pixivMedia" => pixiv::parse(input, &parsed_context()),
        "motionPhotoXmp" => motion_photo::xmp(input),
        "motionPhotoExif" => model::encode(motion_photo::exif()),
        _ => None,
    }
}

pub fn inspect_mp4(bytes: &[u8], start: i64) -> [i64; 3] {
    if bytes.len() > 512 * 1024 || start < 0 {
        return [0, 0, -1];
    }
    mp4::inspect(bytes, start)
}

#[no_mangle]
pub extern "system" fn Java_com_example_videoparser_core_RustCore_transform(
    mut env: JNIEnv,
    _this: JObject,
    operation: JString,
    input: JString,
    context: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<jstring> {
        let operation: String = env.get_string(&operation)?.into();
        let input: String = env.get_string(&input)?.into();
        let context: String = env.get_string(&context)?.into();
        Ok(match transform(&operation, &input, &context) {
            Some(value) => env.new_string(value)?.into_raw(),
            None => ptr::null_mut(),
        })
    }));
    match result {
        Ok(Ok(value)) => value,
        _ => {
            let _ = env.throw_new(
                "java/lang/IllegalStateException",
                "Rust parser bridge failed",
            );
            ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_videoparser_core_RustCore_inspectMp4(
    mut env: JNIEnv,
    _this: JObject,
    bytes: JByteArray,
    start: jlong,
) -> jlongArray {
    let result = catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<jlongArray> {
        let values = if env.get_array_length(&bytes)? > 512 * 1024 {
            [0, 0, -1]
        } else {
            inspect_mp4(&env.convert_byte_array(&bytes)?, start)
        };
        let array = env.new_long_array(3)?;
        env.set_long_array_region(&array, 0, &values)?;
        Ok(array.into_raw())
    }));
    match result {
        Ok(Ok(value)) => value,
        _ => {
            let _ = env.throw_new("java/lang/IllegalStateException", "Rust MP4 bridge failed");
            ptr::null_mut()
        }
    }
}
