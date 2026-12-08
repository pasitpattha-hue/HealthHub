Option Explicit

Dim fso, shell, baseDir, exePath, pyScript, extraArgs, i, cmd, fallbackHtml
Set fso = CreateObject("Scripting.FileSystemObject")
Set shell = CreateObject("WScript.Shell")

baseDir = fso.GetParentFolderName(WScript.ScriptFullName)
exePath = baseDir & "\desktop\release\win-unpacked\HealthHub Crystal.exe"
pyScript = baseDir & "\start-desktop.pyw"
fallbackHtml = baseDir & "\desktop\dist\index.html"

If fso.FileExists(exePath) Then
    shell.Run """" & exePath & """", 1, False
    WScript.Quit 0
End If

extraArgs = ""
For i = 0 To WScript.Arguments.Count - 1
    extraArgs = extraArgs & " " & """" & WScript.Arguments(i) & """"
Next

cmd = "pythonw """ & pyScript & """" & extraArgs

On Error Resume Next
shell.Run cmd, 0, False
If Err.Number <> 0 Then
    Err.Clear
    If fso.FileExists(fallbackHtml) Then
        shell.Run """" & fallbackHtml & """", 1, False
    End If
End If
On Error GoTo 0
