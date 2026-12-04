// Poll the protected stats endpoint; keep the operator token only for this browser session.
let apiToken = sessionStorage.getItem('engineApiToken') || '';

async function refresh() {
  const headers = apiToken ? { Authorization: `Bearer ${apiToken}` } : {};
  let res = await fetch('/api/stats', { headers });
  if (res.status === 401) {
    apiToken = prompt('Enter the engine API token') || '';
    if (!apiToken) return;
    sessionStorage.setItem('engineApiToken', apiToken);
    res = await fetch('/api/stats', { headers: { Authorization: `Bearer ${apiToken}` } });
  }
  if (!res.ok) {
    document.getElementById('failures').textContent = `Dashboard data unavailable (${res.status})`;
    return;
  }
  const data = await res.json();
  document.getElementById('workflows').textContent = `${data.workflows.completed}/${data.workflows.total}`;
  document.getElementById('failed').textContent = data.workflows.failed;
  document.getElementById('workers').textContent = data.workers.online;
  document.getElementById('retries').textContent = data.activities.retry_wait + data.activities.leased_attempts;
  document.getElementById('dlq').textContent = data.activities.dlq;
  document.getElementById('throughput').textContent = data.throughput_per_sec.toFixed(2);
  document.getElementById('latency').textContent = Math.round(data.p50_latency_ms);
  document.getElementById('tailLatency').textContent = `${Math.round(data.p95_latency_ms)} / ${Math.round(data.p99_latency_ms)}`;
  document.getElementById('activities').innerHTML = Object.entries(data.activities.by_status)
    .map(([k, v]) => `<div class="pill"><strong>${v}</strong><br>${k}</div>`).join('');
  document.getElementById('failures').textContent = data.failures.length
    ? data.failures.map(f => `${f.activity_id} attempts=${f.attempts} ${f.error}`).join('\n')
    : 'No DLQ failures';
}
refresh();
setInterval(refresh, 1500);
