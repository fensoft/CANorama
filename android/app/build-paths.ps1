# Resolve physical directory identities before comparing or deleting staging paths.
# Cloud placeholder reparse points are allowed; junction/symlink aliases are not.
if(-not ('CanoramaBuildPath' -as [type])){
    Add-Type -TypeDefinition @"
using System;
using System.ComponentModel;
using System.Runtime.InteropServices;
using System.Text;
using Microsoft.Win32.SafeHandles;
public static class CanoramaBuildPath {
    [DllImport("kernel32.dll", CharSet=CharSet.Unicode, SetLastError=true)]
    static extern SafeFileHandle CreateFile(string path, uint access, uint share, IntPtr security, uint creation, uint flags, IntPtr template);
    [DllImport("kernel32.dll", CharSet=CharSet.Unicode, SetLastError=true)]
    static extern uint GetFinalPathNameByHandle(SafeFileHandle handle, StringBuilder path, uint length, uint flags);
    public static string Resolve(string path) {
        using(var handle=CreateFile(path,0,7,IntPtr.Zero,3,0x02000000,IntPtr.Zero)) {
            if(handle.IsInvalid) throw new Win32Exception(Marshal.GetLastWin32Error());
            var result=new StringBuilder(32768);
            uint length=GetFinalPathNameByHandle(handle,result,(uint)result.Capacity,0);
            if(length==0 || length>=result.Capacity) throw new Win32Exception(Marshal.GetLastWin32Error());
            string value=result.ToString();
            if(value.StartsWith(@"\\?\UNC\")) return @"\\"+value.Substring(8);
            return value.StartsWith(@"\\?\") ? value.Substring(4) : value;
        }
    }
}
"@
}
function Get-CanoramaPhysicalDirectory([string]$Path){
    $absolute=[IO.Path]::GetFullPath($Path)
    $ancestor=$absolute
    $suffix=@()
    while(!(Test-Path -LiteralPath $ancestor)){
        $suffix=@([IO.Path]::GetFileName($ancestor))+$suffix
        $parent=Split-Path $ancestor -Parent
        if(!$parent -or $parent -eq $ancestor){throw 'Build assets path: cannot resolve directory identity.'}
        $ancestor=$parent
    }
    for($check=$ancestor;$check;$check=Split-Path $check -Parent){
        $item=Get-Item -LiteralPath $check -Force
        if(!$item.PSIsContainer -or $item.LinkType -in @('Junction','SymbolicLink')){throw 'Build assets path: directory links or non-directory parents are not allowed.'}
    }
    try {$physical=[CanoramaBuildPath]::Resolve($ancestor)} catch {throw ('Build assets path: cannot resolve physical directory: '+$_.Exception.Message)}
    foreach($part in $suffix){$physical=Join-Path $physical $part}
    return $physical.TrimEnd('\','/')
}
function Test-CanoramaDirectoryOverlap([string]$First,[string]$Second){
    $comparison=[StringComparison]::OrdinalIgnoreCase
    return $First.Equals($Second,$comparison) -or $First.StartsWith($Second+'\',$comparison) -or $Second.StartsWith($First+'\',$comparison)
}
function Assert-CanoramaAssetPaths([string]$Build,[string]$SourceAssets,[string]$FirmwareBundle){
    $stage=Get-CanoramaPhysicalDirectory (Join-Path $Build 'assets')
    $source=Get-CanoramaPhysicalDirectory $SourceAssets
    if(Test-CanoramaDirectoryOverlap $stage $source){throw 'Build assets path: staging and original source assets must not overlap.'}
    if($FirmwareBundle){
        $firmware=Get-CanoramaPhysicalDirectory $FirmwareBundle
        if(Test-CanoramaDirectoryOverlap $stage $firmware){throw 'Build assets path: firmware source and staging must not overlap.'}
    }
}
