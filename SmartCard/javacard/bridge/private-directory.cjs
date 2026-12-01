const fs=require('node:fs');
const {execFileSync}=require('node:child_process');
const path=require('node:path');
function privateDirectory(directory){
  const target=path.resolve(directory);fs.mkdirSync(target,{recursive:true,mode:0o700});
  if(process.platform==='win32'){
    const shell=path.join(process.env.SystemRoot||'C:/Windows','System32/WindowsPowerShell/v1.0/powershell.exe');
    const sid=execFileSync(shell,['-NoProfile','-NonInteractive','-Command','[System.Security.Principal.WindowsIdentity]::GetCurrent().User.Value'],{encoding:'utf8',windowsHide:true}).trim();
    if(!/^S-1-5-\d+(?:-\d+)+$/.test(sid))throw new Error('STATE_OWNER_UNKNOWN');
    execFileSync('icacls.exe',[target,'/inheritance:r','/grant:r','*'+sid+':(OI)(CI)F'],{stdio:'ignore',windowsHide:true});
  }else fs.chmodSync(target,0o700);
}
module.exports={privateDirectory};
