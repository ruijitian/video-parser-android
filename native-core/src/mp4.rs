struct Mp4Box<'a> {
    kind: &'a [u8],
    size: u64,
    header: usize,
}

fn uint(bytes: &[u8], offset: usize) -> Option<u32> {
    Some(u32::from_be_bytes(
        bytes.get(offset..offset.checked_add(4)?)?.try_into().ok()?,
    ))
}

fn read_box(bytes: &[u8], offset: usize, limit: usize) -> Option<Mp4Box<'_>> {
    if offset > limit || limit - offset < 8 {
        return None;
    }
    let size32 = uint(bytes, offset)?;
    let header = if size32 == 1 { 16 } else { 8 };
    let size = match size32 {
        0 => (limit - offset) as u64,
        1 => {
            if limit - offset < 16 {
                return None;
            }
            (u64::from(uint(bytes, offset + 8)?) << 32) | u64::from(uint(bytes, offset + 12)?)
        }
        size => u64::from(size),
    };
    if size < header as u64 || size > (i64::MAX as u64).checked_sub(offset as u64)? {
        return None;
    }
    Some(Mp4Box {
        kind: bytes.get(offset + 4..offset + 8)?,
        size,
        header,
    })
}

fn dimensions(bytes: &[u8], start: usize, limit: usize, depth: u8) -> Option<(u32, u32)> {
    if depth > 3 {
        return None;
    }
    let mut offset = start;
    while offset <= limit && limit - offset >= 8 {
        let item = read_box(bytes, offset, limit)?;
        let end = ((offset as u64 + item.size).min(limit as u64)) as usize;
        if item.kind == b"tkhd" && item.size >= 92 && item.size <= (limit - offset) as u64 {
            let width = uint(bytes, end - 8)? >> 16;
            let height = uint(bytes, end - 4)? >> 16;
            if (16..=16384).contains(&width) && (16..=16384).contains(&height) {
                return Some((width, height));
            }
        }
        if item.kind == b"moov" || item.kind == b"trak" {
            if let Some(found) = dimensions(bytes, offset + item.header, end, depth + 1) {
                return Some(found);
            }
        }
        if item.size > (limit - offset) as u64 {
            return None;
        }
        offset += item.size as usize;
    }
    None
}

fn next_offset(bytes: &[u8], begin: usize, start: i64, depth: u8) -> Option<i64> {
    if depth > 3 || start < 0 {
        return None;
    }
    let mut offset = begin;
    while offset <= bytes.len() && bytes.len() - offset >= 8 {
        let item = read_box(bytes, offset, bytes.len())?;
        if item.size > (bytes.len() - offset) as u64 {
            if item.kind == b"moov" || item.kind == b"trak" {
                return next_offset(bytes, offset + item.header, start, depth + 1);
            }
            return start
                .checked_add(offset as i64)?
                .checked_add(i64::try_from(item.size).ok()?);
        }
        offset += item.size as usize;
    }
    if offset > 0 {
        start.checked_add(offset as i64)
    } else {
        None
    }
}

pub fn inspect(bytes: &[u8], start: i64) -> [i64; 3] {
    match dimensions(bytes, 0, bytes.len(), 0) {
        Some((width, height)) => [i64::from(width), i64::from(height), -1],
        None => [0, 0, next_offset(bytes, 0, start, 0).unwrap_or(-1)],
    }
}
