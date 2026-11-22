<#
.SYNOPSIS
  Liga/desliga o RivaTuner Statistics Server (overlay do PC) para o PC Cloud.

.DESCRIPTION
  Feito para ser um "comando do servidor" do Apollo, marcado como elevado (o RTSS exige
  administrador). Se o RTSS estiver aberto, fecha; senao, abre minimizado na bandeja e o
  overlay aparece com o perfil configurado no proprio RivaTuner.
#>
param(
    [string]$RtssPath = 'C:\Program Files (x86)\RivaTuner Statistics Server\RTSS.exe'
)

$running = Get-Process -Name 'RTSS' -ErrorAction SilentlyContinue
if ($running) {
    # EncoderServer* are RTSS helpers; close them too so nothing is left behind
    Stop-Process -Name 'RTSS', 'EncoderServer', 'EncoderServer64' -Force -ErrorAction SilentlyContinue
} elseif (Test-Path $RtssPath) {
    Start-Process -FilePath $RtssPath -WindowStyle Minimized
}
