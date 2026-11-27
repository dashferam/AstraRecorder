//! ASTRA audio engine: noise reduction and Studio Voice DSP (same algorithms as the Kotlin implementation).
pub mod enhancement;
pub mod ffi;
pub mod filters;
pub mod noise;

#[no_mangle]
pub extern "C" fn astra_engine_version() -> u32 {
    3
}

#[cfg(test)]
mod tests {
    #[test]
    fn version_is_three() {
        assert_eq!(super::astra_engine_version(), 3);
    }
}
