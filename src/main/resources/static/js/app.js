document.addEventListener('DOMContentLoaded', function () {
    // Light / dark theme toggle
    document.querySelectorAll('[data-theme-toggle]').forEach(function (button) {
        button.addEventListener('click', function () {
            var next = document.documentElement.getAttribute('data-theme') === 'dark' ? 'light' : 'dark';
            document.documentElement.setAttribute('data-theme', next);
            try { localStorage.setItem('theme', next); } catch (e) { /* ignore */ }
        });
    });

    // Click feedback: every button, menu item and avatar glows when pressed, solid buttons also show a ripple
    document.addEventListener('pointerdown', function (event) {
        var target = event.target.closest('.btn, .nav-link, .avatar');
        if (!target) { return; }
        target.classList.remove('fx-glow');
        void target.offsetWidth; // restart the animation when clicked again quickly
        target.classList.add('fx-glow');
        target.addEventListener('animationend', function done(e) {
            if (e.animationName === 'ripple') { return; }
            target.classList.remove('fx-glow');
            target.removeEventListener('animationend', done);
        });
        if (target.classList.contains('btn') && !target.classList.contains('bell')) {
            var rect = target.getBoundingClientRect();
            var ripple = document.createElement('span');
            ripple.className = 'ripple';
            ripple.style.left = (event.clientX - rect.left) + 'px';
            ripple.style.top = (event.clientY - rect.top) + 'px';
            target.appendChild(ripple);
            setTimeout(function () { ripple.remove(); }, 650);
        }
    });

    // Show / hide blocks, for example the "Edit profile" form
    document.querySelectorAll('[data-edit-toggle]').forEach(function (button) {
        button.addEventListener('click', function () {
            button.getAttribute('data-edit-toggle').split(',').forEach(function (id) {
                var block = document.getElementById(id.trim());
                if (block) { block.classList.toggle('hidden'); }
            });
        });
    });

    // Confirmation dialog for sensitive actions
    document.querySelectorAll('form[data-confirm]').forEach(function (form) {
        form.addEventListener('submit', function (event) {
            if (!window.confirm(form.getAttribute('data-confirm'))) {
                event.preventDefault();
            }
        });
    });

    // Show / hide password
    document.querySelectorAll('[data-toggle-password]').forEach(function (button) {
        button.addEventListener('click', function () {
            var input = document.getElementById(button.getAttribute('data-toggle-password'));
            var show = input.type === 'password';
            input.type = show ? 'text' : 'password';
            button.textContent = show ? 'Hide' : 'Show';
        });
    });

    // Password strength meter (registration)
    var pw = document.getElementById('password');
    var meter = document.getElementById('strength');
    if (pw && meter) {
        pw.addEventListener('input', function () {
            var v = pw.value;
            var score = 0;
            if (v.length >= 10) score++;
            if (/[a-z]/.test(v) && /[A-Z]/.test(v)) score++;
            if (/\d/.test(v)) score++;
            if (/[^\w\s]/.test(v)) score++;
            meter.value = score;
        });
    }

    // Show the chosen file name in the upload control
    document.querySelectorAll('input[type=file][data-file-label]').forEach(function (input) {
        input.addEventListener('change', function () {
            var label = document.getElementById(input.getAttribute('data-file-label'));
            if (label) label.textContent = input.files.length ? input.files[0].name : 'No file chosen';
        });
    });

    // Avatar fallback: show the initial letter when there is no photo
    document.querySelectorAll('img.avatar-img').forEach(function (img) {
        var hide = function () { img.classList.add('missing'); };
        img.addEventListener('error', hide);
        if (img.complete && img.naturalWidth === 0) hide();
    });

    // Auto-hide flash messages
    document.querySelectorAll('.alert[data-autohide]').forEach(function (alertBox) {
        setTimeout(function () { alertBox.classList.add('hide'); }, 7000);
    });
});