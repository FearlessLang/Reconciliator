#![windows_subsystem = "windows"]
use std::ffi::OsString;
use std::os::windows::ffi::OsStringExt;
use std::os::windows::process::CommandExt;
use std::process::Command;

unsafe extern "system" { fn GetSystemDirectoryW(buffer: *mut u16, size: u32) -> u32; }

fn main(){
  let args: Vec<OsString>= std::env::args_os().collect();
  assert!(args.len() == 3);
  let hex= args[1].to_str().unwrap().strip_prefix("Base16:").unwrap();
  assert!(hex.len() % 4 == 0);
  let byte= |i: usize| u16::from_str_radix(&hex[i..i + 2], 16).unwrap();
  let program: Vec<u16>= (0..hex.len() / 4).map(|i| byte(4*i) | byte(4*i + 2) << 8).collect();
  let name= OsString::from_wide(&program).to_string_lossy().to_ascii_lowercase();
  if !name.ends_with(".cmd") && !name.ends_with(".bat"){ Command::new(OsString::from_wide(&program)).arg(&args[2]).spawn().unwrap(); return; }
  let mut system= vec![0u16; 32768];
  let length= unsafe{ GetSystemDirectoryW(system.as_mut_ptr(), 32768) } as usize;
  assert!(length > 0 && length < 32768);
  system.truncate(length);
  let mut cmd= OsString::from_wide(&system);
  cmd.push("\\cmd.exe");
  let names: Vec<String>= (0..).map(|i| format!("P{i}")).filter(|n| std::env::var_os(n).is_none()).take(2).collect();
  Command::new(cmd)
    .raw_arg(format!("/d /v:off /s /c \"set {0}=&set {1}=&\"%{0}%\" \"%{1}%\"\"", names[0], names[1]))
    .env(&names[0], OsString::from_wide(&program))
    .env(&names[1], &args[2])
    .spawn().unwrap();
}
