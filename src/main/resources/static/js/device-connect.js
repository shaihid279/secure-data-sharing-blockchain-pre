/* SecureShare: connect a real IoT device to the browser (Bluetooth LE or USB serial) and forward its readings
   to the platform, where they are encrypted for the owner. Works with a strict CSP (no inline code). */
(function () {
    'use strict';

    var panel = document.getElementById('livePanel');
    if (!panel) { return; }

    var endpoint = panel.getAttribute('data-endpoint');
    var batchSize = parseInt(panel.getAttribute('data-batch'), 10) || 20;
    var csrfInput = panel.querySelector('input[name=_csrf]');
    var deviceSelect = document.getElementById('liveDevice');
    var baudSelect = document.getElementById('liveBaud');
    var bleButton = document.getElementById('liveBle');
    var usbButton = document.getElementById('liveUsb');
    var stopButton = document.getElementById('liveStop');
    var dot = document.getElementById('liveDot');
    var statusText = document.getElementById('liveStatus');
    var helpText = document.getElementById('liveHelp');
    var valueText = document.getElementById('liveValue');
    var unitText = document.getElementById('liveUnit');
    var logBody = document.getElementById('liveLog');

    var NUS_SERVICE = '6e400001-b5a3-f393-e0a9-e50e24dcca9e';
    var NUS_TX = '6e400003-b5a3-f393-e0a9-e50e24dcca9e';
    var MAX_QUEUE = 100;
    var MAX_LOG_ROWS = 30;

    var queue = [];
    var sending = false;
    var disconnectAction = null;

    // ---------- status and log ----------

    function setStatus(text, connected) {
        statusText.textContent = text;
        dot.classList.toggle('dot-ok', connected);
        dot.classList.toggle('dot-bad', !connected);
    }

    function setConnectedUi(connected) {
        stopButton.classList.toggle('hidden', !connected);
        bleButton.disabled = connected || !deviceSelect || deviceSelect.options.length === 0;
        usbButton.disabled = connected || !deviceSelect || deviceSelect.options.length === 0;
        if (deviceSelect) { deviceSelect.disabled = connected || deviceSelect.options.length === 0; }
    }

    function addLogRow(value, unit, result) {
        var row = document.createElement('tr');
        [new Date().toLocaleTimeString(), value + (unit ? ' ' + unit : ''), result].forEach(function (text) {
            var cell = document.createElement('td');
            cell.textContent = text;
            row.appendChild(cell);
        });
        logBody.insertBefore(row, logBody.firstChild);
        while (logBody.children.length > MAX_LOG_ROWS) { logBody.removeChild(logBody.lastChild); }
    }

    // ---------- sending readings to the server ----------

    function describe(result) {
        if (result.status === 'stored-encrypted') { return 'Encrypted file stored'; }
        return 'Buffered ' + result.buffered + ' / ' + result.batchSize;
    }

    function sendNext() {
        if (sending || queue.length === 0) { return; }
        sending = true;
        var reading = queue.shift();
        var body = new URLSearchParams();
        body.set('value', String(reading.value));
        body.set('unit', reading.unit);
        if (csrfInput) { body.set('_csrf', csrfInput.value); }
        fetch(endpoint + '/' + encodeURIComponent(reading.deviceId) + '/live', {
            method: 'POST',
            credentials: 'same-origin',
            headers: { 'Accept': 'application/json', 'Content-Type': 'application/x-www-form-urlencoded' },
            body: body.toString()
        }).then(function (response) {
            if (!response.ok) { throw new Error('Server answered ' + response.status); }
            return response.json();
        }).then(function (result) {
            addLogRow(reading.value, reading.unit, describe(result));
        }).catch(function (error) {
            addLogRow(reading.value, reading.unit, 'Not saved: ' + error.message);
        }).then(function () {
            sending = false;
            sendNext();
        });
    }

    function emit(value, unit) {
        if (!isFinite(value)) { return; }
        var shown = Math.round(value * 1000) / 1000;
        valueText.textContent = String(shown);
        unitText.textContent = unit;
        if (queue.length >= MAX_QUEUE) { queue.shift(); }
        queue.push({ deviceId: deviceSelect.value, value: shown, unit: unit });
        sendNext();
    }

    // ---------- text lines (USB serial and Bluetooth UART) ----------

    function createLineParser(unit) {
        var pending = '';
        var timer = null;

        function readNumber(line) {
            var match = /-?\d+(?:\.\d+)?/.exec(line);
            if (match) { emit(parseFloat(match[0]), unit); }
        }

        function flush() {
            timer = null;
            if (pending.trim().length > 0) { readNumber(pending); }
            pending = '';
        }

        return function (text) {
            if (timer) { clearTimeout(timer); timer = null; }
            pending += text;
            var lines = pending.split(/\r?\n|\r/);
            pending = lines.pop();
            lines.forEach(function (line) {
                if (line.trim().length > 0) { readNumber(line); }
            });
            // A device that sends numbers without a line break: use what has arrived after a short pause.
            if (pending.length > 0) { timer = setTimeout(flush, 400); }
        };
    }

    // ---------- Bluetooth Low Energy ----------

    function parseHeartRate(view) {
        var flags = view.getUint8(0);
        return (flags & 0x01) ? view.getUint16(1, true) : view.getUint8(1);
    }

    function parseTemperature(view) { return view.getInt16(0, true) / 100; }

    function parseHumidity(view) { return view.getUint16(0, true) / 100; }

    function subscribe(server, serviceName, characteristicName, handler) {
        return server.getPrimaryService(serviceName)
            .then(function (service) { return service.getCharacteristic(characteristicName); })
            .then(function (characteristic) {
                return characteristic.startNotifications().then(function () {
                    characteristic.addEventListener('characteristicvaluechanged', function (event) {
                        handler(event.target.value);
                    });
                    return 1;
                });
            })
            .catch(function () { return 0; });
    }

    function connectBluetooth() {
        if (!navigator.bluetooth) {
            helpText.textContent = 'This browser cannot use Bluetooth. Open this page in Chrome or Edge on a computer.';
            return;
        }
        var device;
        navigator.bluetooth.requestDevice({
            acceptAllDevices: true,
            optionalServices: ['heart_rate', 'environmental_sensing', NUS_SERVICE]
        }).then(function (picked) {
            device = picked;
            setStatus('Connecting to ' + (device.name || 'device') + '...', false);
            return device.gatt.connect();
        }).then(function (server) {
            var textParser = createLineParser('');
            var decoder = new TextDecoder('utf-8');
            return Promise.all([
                subscribe(server, 'heart_rate', 'heart_rate_measurement', function (view) { emit(parseHeartRate(view), 'bpm'); }),
                subscribe(server, 'environmental_sensing', 'temperature', function (view) { emit(parseTemperature(view), 'C'); }),
                subscribe(server, 'environmental_sensing', 'humidity', function (view) { emit(parseHumidity(view), '%'); }),
                subscribe(server, NUS_SERVICE, NUS_TX, function (view) { textParser(decoder.decode(view)); })
            ]).then(function (counts) {
                var total = counts.reduce(function (a, b) { return a + b; }, 0);
                if (total === 0) {
                    device.gatt.disconnect();
                    throw new Error('This device does not send readings in a supported way (heart rate, temperature, humidity or Bluetooth UART).');
                }
                device.addEventListener('gattserverdisconnected', function () {
                    disconnectAction = null;
                    setStatus('Disconnected', false);
                    setConnectedUi(false);
                });
                disconnectAction = function () {
                    if (device.gatt.connected) { device.gatt.disconnect(); }
                };
                setStatus('Connected to ' + (device.name || 'device'), true);
                helpText.textContent = 'Receiving live readings. Every ' + batchSize + ' readings are encrypted into a new file.';
                setConnectedUi(true);
            });
        }).catch(function (error) {
            if (error && error.name === 'NotFoundError') {
                setStatus('Not connected', false);
                helpText.textContent = 'No device was chosen.';
            } else {
                setStatus('Not connected', false);
                helpText.textContent = 'Could not connect: ' + (error && error.message ? error.message : error);
            }
            setConnectedUi(false);
        });
    }

    // ---------- USB serial ----------

    function connectUsb() {
        if (!navigator.serial) {
            helpText.textContent = 'This browser cannot use USB serial. Open this page in Chrome or Edge on a computer.';
            return;
        }
        var port;
        var reader;
        var closed = false;
        navigator.serial.requestPort().then(function (picked) {
            port = picked;
            setStatus('Opening the USB port...', false);
            return port.open({ baudRate: parseInt(baudSelect.value, 10) || 115200 });
        }).then(function () {
            var parser = createLineParser('');
            var decoder = new TextDecoderStream();
            var piped = port.readable.pipeTo(decoder.writable).catch(function () { /* closed */ });
            reader = decoder.readable.getReader();

            disconnectAction = function () {
                closed = true;
                reader.cancel().catch(function () { /* ignore */ }).then(function () {
                    return piped;
                }).then(function () {
                    return port.close();
                }).catch(function () { /* ignore */ }).then(function () {
                    disconnectAction = null;
                    setStatus('Disconnected', false);
                    setConnectedUi(false);
                });
            };

            function pump() {
                reader.read().then(function (chunk) {
                    if (chunk.done) {
                        if (!closed) {
                            disconnectAction = null;
                            setStatus('Disconnected', false);
                            setConnectedUi(false);
                        }
                        return;
                    }
                    parser(chunk.value);
                    pump();
                }).catch(function () {
                    if (!closed) {
                        disconnectAction = null;
                        setStatus('Disconnected', false);
                        setConnectedUi(false);
                    }
                });
            }

            setStatus('Connected over USB', true);
            helpText.textContent = 'Receiving live readings. The device should print one number per line.';
            setConnectedUi(true);
            pump();
        }).catch(function (error) {
            if (error && error.name === 'NotFoundError') {
                helpText.textContent = 'No port was chosen.';
            } else {
                helpText.textContent = 'Could not open the port: ' + (error && error.message ? error.message : error);
            }
            setStatus('Not connected', false);
            setConnectedUi(false);
        });
    }

    // ---------- buttons ----------

    if (!navigator.bluetooth) { bleButton.title = 'Needs Chrome or Edge'; }
    if (!navigator.serial) { usbButton.title = 'Needs Chrome or Edge'; }

    bleButton.addEventListener('click', connectBluetooth);
    usbButton.addEventListener('click', connectUsb);
    stopButton.addEventListener('click', function () {
        if (disconnectAction) { disconnectAction(); }
    });

    setConnectedUi(false);
})();