/* SecureShare charts: dependency-free SVG charts (bar, hbar, line, donut), compatible with a strict CSP. */
(function () {
    'use strict';
    var NS = 'http://www.w3.org/2000/svg';
    var PALETTE = 6;

    function svgEl(name, attrs, parent) {
        var node = document.createElementNS(NS, name);
        Object.keys(attrs).forEach(function (key) { node.setAttribute(key, attrs[key]); });
        if (parent) { parent.appendChild(node); }
        return node;
    }

    function addText(parent, x, y, content, cls, anchor) {
        var node = svgEl('text', { x: x, y: y, 'class': cls, 'text-anchor': anchor || 'middle' }, parent);
        node.textContent = content;
        return node;
    }

    function shorten(label, max) {
        return label.length > max ? label.slice(0, max - 1) + '\u2026' : label;
    }

    function format(value, decimals) {
        return Number(value).toLocaleString(undefined, { minimumFractionDigits: 0, maximumFractionDigits: decimals });
    }

    function niceMax(value, decimals) {
        if (value <= 0) { return 4; }
        if (decimals === 0 && value <= 20) { return Math.max(4, Math.ceil(value / 4) * 4); }
        var power = Math.pow(10, Math.floor(Math.log10(value)));
        var n = value / power;
        var m = n <= 1 ? 1 : n <= 2 ? 2 : n <= 5 ? 5 : 10;
        return m * power;
    }

    function legend(host, names) {
        var box = document.createElement('div');
        box.className = 'chart-legend';
        names.forEach(function (name, i) {
            var item = document.createElement('span');
            item.className = 'legend-item';
            var swatch = document.createElement('i');
            swatch.className = 'swatch sw' + (i % PALETTE);
            item.appendChild(swatch);
            item.appendChild(document.createTextNode(name));
            box.appendChild(item);
        });
        host.appendChild(box);
    }

    function emptyState(host) {
        var box = document.createElement('div');
        box.className = 'empty';
        box.textContent = 'No data yet.';
        host.appendChild(box);
    }

    function gridLines(svg, cfg, max, box) {
        for (var g = 0; g <= 4; g++) {
            var y = box.top + box.height - (box.height * g / 4);
            svgEl('line', { x1: box.left, x2: box.left + box.width, y1: y, y2: y, 'class': 'chart-grid' }, svg);
            addText(svg, box.left - 8, y + 4, format(max * g / 4, cfg.decimals), 'chart-text', 'end');
        }
        if (cfg.unit) { addText(svg, box.left, 10, cfg.unit, 'chart-text', 'start'); }
    }

    function drawBar(host, cfg) {
        var W = 560, H = 270;
        var box = { left: 52, top: 20, width: W - 52 - 12, height: H - 20 - 44 };
        var svg = svgEl('svg', { viewBox: '0 0 ' + W + ' ' + H, role: 'img', 'aria-label': cfg.title }, host);
        var flat = [].concat.apply([], cfg.series);
        var max = niceMax(Math.max.apply(null, flat), cfg.decimals);
        gridLines(svg, cfg, max, box);
        var n = cfg.labels.length, k = cfg.series.length;
        var groupW = box.width / n;
        var barW = Math.min(46, groupW * 0.72 / k);
        cfg.labels.forEach(function (label, i) {
            var startX = box.left + i * groupW + (groupW - barW * k) / 2;
            cfg.series.forEach(function (series, j) {
                var h = box.height * series[i] / max;
                var x = startX + j * barW;
                svgEl('rect', { x: x, y: box.top + box.height - h, width: Math.max(barW - 3, 1), height: Math.max(h, 0),
                    rx: 4, 'class': 'chart-bar s' + (j % PALETTE) }, svg);
                if (series[i] > 0) {
                    addText(svg, x + (barW - 3) / 2, box.top + box.height - h - 5, format(series[i], cfg.decimals), 'chart-value');
                }
            });
            addText(svg, box.left + i * groupW + groupW / 2, H - 20, shorten(label, 12), 'chart-text');
        });
        if (k > 1) { legend(host, cfg.names); }
    }

    function drawHBar(host, cfg) {
        var rowH = 30, W = 560, left = 170, right = 56, top = 6;
        var H = cfg.labels.length * rowH + top * 2;
        var svg = svgEl('svg', { viewBox: '0 0 ' + W + ' ' + H, role: 'img', 'aria-label': cfg.title }, host);
        var values = cfg.series[0];
        var max = niceMax(Math.max.apply(null, values), cfg.decimals);
        var width = W - left - right;
        cfg.labels.forEach(function (label, i) {
            var y = top + i * rowH;
            addText(svg, left - 10, y + rowH / 2 + 4, shorten(label, 26), 'chart-text', 'end');
            var w = width * values[i] / max;
            svgEl('rect', { x: left, y: y + 5, width: Math.max(w, values[i] > 0 ? 4 : 0), height: rowH - 10, rx: 5,
                'class': 'chart-bar s' + (i % PALETTE) }, svg);
            addText(svg, left + Math.max(w, 4) + 8, y + rowH / 2 + 4, format(values[i], cfg.decimals), 'chart-value', 'start');
        });
    }

    function drawLine(host, cfg) {
        var W = 560, H = 260;
        var box = { left: 52, top: 22, width: W - 52 - 20, height: H - 22 - 40 };
        var svg = svgEl('svg', { viewBox: '0 0 ' + W + ' ' + H, role: 'img', 'aria-label': cfg.title }, host);
        var values = cfg.series[0];
        var max = niceMax(Math.max.apply(null, values), cfg.decimals);
        gridLines(svg, cfg, max, box);
        var n = values.length;
        var points = values.map(function (v, i) {
            return { x: box.left + (n === 1 ? box.width / 2 : box.width * i / (n - 1)), y: box.top + box.height - box.height * v / max, v: v };
        });
        var baseY = box.top + box.height;
        var area = 'M' + points[0].x + ' ' + baseY + ' ' + points.map(function (p) { return 'L' + p.x + ' ' + p.y; }).join(' ')
            + ' L' + points[n - 1].x + ' ' + baseY + ' Z';
        svgEl('path', { d: area, 'class': 'chart-area' }, svg);
        svgEl('polyline', { points: points.map(function (p) { return p.x + ',' + p.y; }).join(' '), 'class': 'chart-line' }, svg);
        points.forEach(function (p, i) {
            svgEl('circle', { cx: p.x, cy: p.y, r: 4.5, 'class': 'chart-dot' }, svg);
            if (p.v > 0) { addText(svg, p.x, p.y - 10, format(p.v, cfg.decimals), 'chart-value'); }
            addText(svg, p.x, H - 16, shorten(cfg.labels[i], 8), 'chart-text');
        });
    }

    function drawDonut(host, cfg) {
        var values = cfg.series[0];
        var total = values.reduce(function (a, b) { return a + b; }, 0);
        var size = 220, c = size / 2, r = 72, circumference = 2 * Math.PI * r;
        var svg = svgEl('svg', { viewBox: '0 0 ' + size + ' ' + size, role: 'img', 'aria-label': cfg.title, 'class': 'donut' }, host);
        svgEl('circle', { cx: c, cy: c, r: r, 'class': 'chart-ring' }, svg);
        var offset = 0;
        values.forEach(function (v, i) {
            if (v <= 0) { return; }
            var len = circumference * v / total;
            svgEl('circle', { cx: c, cy: c, r: r, 'class': 'chart-seg st' + (i % PALETTE),
                'stroke-dasharray': len + ' ' + (circumference - len), 'stroke-dashoffset': -offset,
                transform: 'rotate(-90 ' + c + ' ' + c + ')' }, svg);
            offset += len;
        });
        addText(svg, c, c + 4, format(total, 0), 'chart-center');
        addText(svg, c, c + 24, 'total', 'chart-text');
        legend(host, cfg.labels.map(function (label, i) { return label + ' (' + format(values[i], 0) + ')'; }));
    }

    function init() {
        document.querySelectorAll('[data-chart]').forEach(function (host) {
            var labels = (host.getAttribute('data-labels') || '').split('|').filter(function (s) { return s.length > 0; });
            var series = (host.getAttribute('data-values') || '').split(';').map(function (part) {
                return part.split(',').map(function (s) { var v = parseFloat(s); return isNaN(v) ? 0 : v; });
            });
            series = series.map(function (s) {
                while (s.length < labels.length) { s.push(0); }
                return s.slice(0, labels.length);
            });
            var total = [].concat.apply([], series).reduce(function (a, b) { return a + b; }, 0);
            if (labels.length === 0 || total === 0) { emptyState(host); return; }
            var cfg = {
                title: host.getAttribute('data-title') || 'Chart',
                unit: host.getAttribute('data-unit') || '',
                decimals: parseInt(host.getAttribute('data-decimals') || '0', 10),
                labels: labels,
                series: series,
                names: (host.getAttribute('data-series') || '').split('|')
            };
            var type = host.getAttribute('data-chart');
            if (type === 'hbar') { drawHBar(host, cfg); }
            else if (type === 'line') { drawLine(host, cfg); }
            else if (type === 'donut') { drawDonut(host, cfg); }
            else { drawBar(host, cfg); }
        });
    }

    if (document.readyState === 'loading') { document.addEventListener('DOMContentLoaded', init); } else { init(); }
})();