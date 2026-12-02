param(
    [string]$JdkHome=$env:JAVA_HOME,
    [string]$KitRoot='C:\JavaCardKit',
    [string]$Reader='JAVACOS Virtual Contact Reader 0',
    [int]$TimeoutSeconds=90
)
$ErrorActionPreference='Stop'
$smartCardRoot=(Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$projectFile=Join-Path $smartCardRoot 'javacard\applet\MemberCard.jcproj'
$ideFile=Join-Path $KitRoot 'SDK\Tools\JCIDE\JCIDE.exe'
if(-not(Test-Path -LiteralPath $ideFile)){throw 'Khong tim thay JCIDE. Cai JavaCardKit hoac truyen -KitRoot.'}
if(-not $JdkHome){throw 'Can JDK 17+ de kiem tra ket noi PC/SC.'}
$java=Join-Path $JdkHome 'bin\java.exe'
$classPath=(Join-Path $smartCardRoot 'javacard\build\classes\java\main')+';'+(Join-Path $smartCardRoot 'javacard\build\runtime\*')
& (Join-Path $PSScriptRoot 'initialize-jcide-project.ps1') -ProjectFile $projectFile
function Get-NativeReady {
    try {
        $raw='{"action":"health"}' | & $java '-cp' $classPath 'com.smarteshop.bridge.RuntimeWorker' '--engine=pcsc' "--reader=$Reader" 2>$null
        if($LASTEXITCODE-ne0){return $false}
        $health=($raw -join '') | ConvertFrom-Json
        return $health.ok -and $health.engine-eq'JCIDE_PCSC' -and $health.cardPresent
    }catch{return $false}
}
Add-Type @'
using System;using System.Text;using System.Collections.Generic;using System.Runtime.InteropServices;
public class NativeJcideStarter {
 public delegate bool Visitor(IntPtr h,IntPtr x);
 [DllImport("user32.dll")]static extern bool EnumWindows(Visitor v,IntPtr x);
 [DllImport("user32.dll")]static extern bool EnumChildWindows(IntPtr h,Visitor v,IntPtr x);
 [DllImport("user32.dll")]static extern uint GetWindowThreadProcessId(IntPtr h,out uint p);
 [DllImport("user32.dll",CharSet=CharSet.Unicode)]static extern int GetWindowText(IntPtr h,StringBuilder s,int n);
 [DllImport("user32.dll",CharSet=CharSet.Unicode,EntryPoint="SendMessageTimeoutW")]static extern IntPtr ReadControlText(IntPtr h,uint m,UIntPtr w,StringBuilder s,uint flags,uint timeout,out UIntPtr result);
 [DllImport("user32.dll",CharSet=CharSet.Unicode)]static extern int GetClassName(IntPtr h,StringBuilder s,int n);
 [DllImport("user32.dll")]static extern bool IsWindowEnabled(IntPtr h);
 [DllImport("user32.dll")]static extern IntPtr GetParent(IntPtr h);
 [DllImport("user32.dll")]static extern int GetDlgCtrlID(IntPtr h);
 [DllImport("user32.dll",CharSet=CharSet.Unicode,EntryPoint="SendMessageW")]static extern IntPtr SendString(IntPtr h,uint m,IntPtr w,string s);
 [DllImport("user32.dll")]static extern IntPtr SendMessage(IntPtr h,uint m,IntPtr w,IntPtr l);
 [DllImport("user32.dll")]public static extern bool PostMessage(IntPtr h,uint m,IntPtr w,IntPtr l);
 // Match the model list even when a fresh project has no saved selection.
 static int StandardIndex(IntPtr h){return unchecked((int)SendString(h,0x158,new IntPtr(-1),"JCVM:Standard 3.0.5").ToInt64());}
 public static IntPtr Model(){IntPtr found=IntPtr.Zero;EnumWindows((h,x)=>{var t=new StringBuilder(256);GetWindowText(h,t,256);if(t.ToString()=="solution:MemberCard")EnumChildWindows(h,(c,y)=>{var cls=new StringBuilder(128);GetClassName(c,cls,128);if(cls.ToString()=="ComboBox"&&StandardIndex(c)>=0)found=c;return true;},IntPtr.Zero);return true;},IntPtr.Zero);return found;}
 // GetWindowText does not retrieve another process's control text.
 public static string Text(IntPtr h){var s=new StringBuilder(256);UIntPtr result;return ReadControlText(h,0x0d,new UIntPtr((uint)s.Capacity),s,2,300,out result)!=IntPtr.Zero?s.ToString():"";}
 public static bool CanDebug(IntPtr main){return main!=IntPtr.Zero&&IsWindowEnabled(main);}
 public static bool ChooseStandard(){var h=Model();if(h==IntPtr.Zero||!IsWindowEnabled(h))return false;var i=StandardIndex(h);if(i<0)return false;SendMessage(h,0x14e,new IntPtr(i),IntPtr.Zero);PostMessage(GetParent(h),0x111,new IntPtr((GetDlgCtrlID(h)&0xffff)|0x10000),h);return true;}
}
'@
$model=[NativeJcideStarter]::Model()
if(Get-NativeReady){
    if($model-ne[IntPtr]::Zero-and[NativeJcideStarter]::Text($model)-ne'JCVM:Standard 3.0.5'){
        throw 'VM dang chay khong phai Standard 3.0.5. Dung VM sau khi luu the, chon dung model roi F8.'
    }
    Write-Output 'JCIDE Standard 3.0.5 / PCSC da san sang.'
    return
}
$ide=@(Get-Process JCIDE -ErrorAction SilentlyContinue | Where-Object {$_.MainWindowHandle-ne0-and$_.MainWindowTitle-match'MemberCard'}) | Select-Object -First 1
if(-not $ide){
    Write-Output 'Dang mo project MemberCard trong JCIDE...'
    $ide=Start-Process -FilePath $ideFile -ArgumentList ('"'+$projectFile+'"') -WorkingDirectory (Split-Path -Parent $projectFile) -WindowStyle Normal -PassThru
}
$started=Get-Date
$debugRequested=$false
$dialogHintShown=$false
while(((Get-Date)-$started).TotalSeconds-lt$TimeoutSeconds){
    if(Get-NativeReady){Write-Output 'JCIDE Standard 3.0.5 / PCSC da san sang.';return}
    $ide.Refresh()
    if($ide.HasExited){$ide=@(Get-Process JCIDE -ErrorAction SilentlyContinue | Where-Object {$_.MainWindowHandle-ne0-and$_.MainWindowTitle-match'MemberCard'}) | Select-Object -First 1;if(-not $ide){throw 'JCIDE da dong truoc khi simulator san sang.'}}
    if(-not $debugRequested-and$ide.MainWindowHandle-ne0-and-not[NativeJcideStarter]::CanDebug($ide.MainWindowHandle)-and-not$dialogHintShown){
        Write-Output 'JCIDE dang cho hop thoai. Neu hoi xem tutorials, chon Cancel; launcher se tu gui F8 sau do.'
        $dialogHintShown=$true
    }
    if(-not $debugRequested-and[NativeJcideStarter]::CanDebug($ide.MainWindowHandle)-and[NativeJcideStarter]::ChooseStandard()){
        Start-Sleep -Milliseconds 300
        [void][NativeJcideStarter]::PostMessage($ide.MainWindowHandle,0x111,[IntPtr]34972,[IntPtr]::Zero)
        $debugRequested=$true
        Write-Output 'Da yeu cau JCIDE F8. Neu hien gioi thieu, chon Cancel; giu cua so JCIDE mo.'
    }
    Start-Sleep -Milliseconds 700
}
throw 'JCIDE chua co the tren PC/SC. Tool > IDE Options: bat Enable PCSC Interface; chon Standard 3.0.5 roi F8.'
