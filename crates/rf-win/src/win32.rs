//! Pointer-width-neutral wrappers for Win32 window/class long APIs.
use windows::Win32::Foundation::HWND;
use windows::Win32::UI::WindowsAndMessaging::{GET_CLASS_LONG_INDEX, WINDOW_LONG_PTR_INDEX};

#[cfg(target_pointer_width = "64")]
pub use windows::Win32::UI::WindowsAndMessaging::{
    GetClassLongPtrW, GetWindowLongPtrW, SetClassLongPtrW, SetWindowLongPtrW,
};

#[cfg(target_pointer_width = "32")]
#[allow(non_snake_case)]
pub unsafe fn GetWindowLongPtrW(hwnd: HWND, index: WINDOW_LONG_PTR_INDEX) -> isize {
    unsafe { windows::Win32::UI::WindowsAndMessaging::GetWindowLongW(hwnd, index) as isize }
}

#[cfg(target_pointer_width = "32")]
#[allow(non_snake_case)]
pub unsafe fn SetWindowLongPtrW(hwnd: HWND, index: WINDOW_LONG_PTR_INDEX, value: isize) -> isize {
    unsafe { windows::Win32::UI::WindowsAndMessaging::SetWindowLongW(hwnd, index, value as i32) as isize }
}

#[cfg(target_pointer_width = "32")]
#[allow(non_snake_case)]
pub unsafe fn GetClassLongPtrW(hwnd: HWND, index: GET_CLASS_LONG_INDEX) -> usize {
    unsafe { windows::Win32::UI::WindowsAndMessaging::GetClassLongW(hwnd, index) as usize }
}

#[cfg(target_pointer_width = "32")]
#[allow(non_snake_case)]
pub unsafe fn SetClassLongPtrW(hwnd: HWND, index: GET_CLASS_LONG_INDEX, value: isize) -> usize {
    unsafe { windows::Win32::UI::WindowsAndMessaging::SetClassLongW(hwnd, index, value as i32) as usize }
}
