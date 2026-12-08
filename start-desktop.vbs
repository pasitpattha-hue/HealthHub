Option Explicit

Dim fso, shell, baseDir, pyScript, extraArgs, i, cmd, fallbackHtml
Set fso = CreateObject("Scripting.FileSystemObject")
Set shell = CreateObject("WScript.Shell")

baseDir = fso.GetParentFolderName(WScript.ScriptFullName)
pyScript = baseDir & "\start-desktop.pyw"
fallbackHtml = baseDir & "\web\index.html"

extraArgs = ""
For i = 0 To WScript.Arguments.Count - 1
    extraArgs = extraArgs & " " & """" & WScript.Arguments(i) & """"
Next

cmd = "pythonw """ & pyScript & """" & extraArgs

On Error Resume Next
shell.Run cmd, 0, False
If Err.Number <> 0 Then
    Err.Clear
    shell.Run """" & fallbackHtml & """", 1, False
End If
On Error GoTo 0
