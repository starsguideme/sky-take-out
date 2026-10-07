$files = @(
  'V:\Jmeter\sky-pack8\result-a1.jtl'
)
foreach($p in $files){
  if(-not (Test-Path $p)){ Write-Output "$p : MISSING"; continue }
  $name = Split-Path $p -Leaf
  $rows = Import-Csv $p
  $n = $rows.Count
  if($n -eq 0){ Write-Output "$name : EMPTY"; continue }
  $ok = ($rows | Where-Object { $_.success -eq 'true' }).Count
  $codes = ($rows | Group-Object responseCode | ForEach-Object { "$($_.Name) x$($_.Count)" }) -join ','
  $times = @($rows | ForEach-Object { [int]$_.elapsed } | Sort-Object)
  $avg = [math]::Round(($times | Measure-Object -Average).Average, 1)
  $p90 = $times[[math]::Floor(($n-1)*0.90)]
  $p95 = $times[[math]::Floor(($n-1)*0.95)]
  $p99 = $times[[math]::Floor(($n-1)*0.99)]
  $mx  = $times[$n-1]
  $t0 = ($rows | Measure-Object -Property timeStamp -Minimum).Minimum
  $t1 = ($rows | ForEach-Object { [long]$_.timeStamp + [int]$_.elapsed } | Measure-Object -Maximum).Maximum
  $dur = ($t1 - $t0) / 1000.0
  $qps = if($dur -gt 0){ [math]::Round($n / $dur, 1) } else { 0 }
  $urls = ($rows | Group-Object URL | ForEach-Object { $_.Name }) -join ' | '
  Write-Output ("== {0}: n={1} ok={2} fail={3}" -f $name,$n,$ok,($n-$ok))
  Write-Output ("   codes[{0}]" -f $codes)
  Write-Output ("   avg={0}ms p90={1} p95={2} p99={3} max={4}ms dur={5}s QPS={6}" -f $avg,$p90,$p95,$p99,$mx,[math]::Round($dur,1),$qps)
  Write-Output ("   urls: {0}" -f $urls)
}
