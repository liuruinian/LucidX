# 重新生成 APISIX Grafana 大盘 JSON：
#  1) 从上游拉原始 JSON（而不是在已处理过的文件上反复改）
#  2) 把 ${DS_PROMETHEUS} 换成数据源 uid prometheus（文件 provisioning 不做输入变量替换）
#  3) 删掉只为导入弹窗服务的 DS_PROMETHEUS 变量与 __inputs
# 全程用 .NET UTF-8 读写：PS 5.1 的 Get-Content/Set-Content 会按 ANSI 处理并加 BOM，
# 一旦 JSON 里有非 ASCII 字符就会被写成乱码，Grafana 直接拒绝加载。
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

$dst = 'g:\K8S_LocalClusterResources\apisix-cluster\grafana\apisix-grafana-dashboard.json'
$url = 'https://raw.githubusercontent.com/apache/apisix-docker/master/example/grafana_conf/dashboards/apisix-grafana-dashboard.json'
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

$raw = (Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 60).Content
if ($raw -is [byte[]]) { $raw = [Text.Encoding]::UTF8.GetString($raw) }

$raw = $raw.Replace('${DS_PROMETHEUS}', 'prometheus')
$obj = $raw | ConvertFrom-Json

$obj.templating.list = @($obj.templating.list | Where-Object { $_.name -ne 'DS_PROMETHEUS' })
$obj.PSObject.Properties.Remove('__inputs')
$obj.id = $null

$json = $obj | ConvertTo-Json -Depth 100
# 校验：能解析回来、没有替换字符（U+FFFD 就是编码没对上）、变量数量对
$check = $json | ConvertFrom-Json
if ($json.Contains([char]0xFFFD)) { throw '生成结果里出现替换字符 U+FFFD，编码有问题' }
if ($check.templating.list.Count -ne 5) { throw "变量数量异常：$($check.templating.list.Count)" }

[IO.File]::WriteAllText($dst, $json, $utf8NoBom)
$vars = ($check.templating.list | ForEach-Object { $_.name }) -join ','
Write-Host "written: $dst"
Write-Host ("size={0} bytes, vars={1}, panels={2}" -f (Get-Item $dst).Length, $vars, $check.panels.Count)
