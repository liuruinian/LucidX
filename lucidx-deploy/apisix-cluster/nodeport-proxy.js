// 宿主机发布端口 -> kind 节点 NodePort 的极简 TCP 转发（跑在 kind 网络里的容器中）
// 环境变量：TARGET=节点容器名（默认 desktop-control-plane）  PORTS=本地:远端,...（默认见下）
const net = require('net');

const target = process.env.TARGET || 'desktop-control-plane';
const ports = (process.env.PORTS || '9080:31080,9443:31443,9180:31180,9000:31900')
    .split(',')
    .map((p) => p.split(':').map(Number));

for (const [local, remote] of ports) {
    net.createServer((client) => {
        const upstream = net.connect(remote, target);
        client.pipe(upstream).pipe(client);
        upstream.on('error', () => client.destroy());
        client.on('error', () => upstream.destroy());
    }).listen(local, '0.0.0.0', () => {
        console.log(`forward 0.0.0.0:${local} -> ${target}:${remote}`);
    });
}
