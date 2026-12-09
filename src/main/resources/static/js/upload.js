document.addEventListener('DOMContentLoaded', function () {
    // Show what belongs in the selected data section
    var select = document.getElementById('category');
    var hint = document.getElementById('categoryHint');
    function showHint() {
        var option = select ? select.options[select.selectedIndex] : null;
        if (hint) { hint.textContent = option ? (option.getAttribute('data-hint') || '') : ''; }
    }
    if (select && hint) {
        select.addEventListener('change', showHint);
        showHint();
    }

    // Large files take a while: tell the user that the server is working
    var form = document.getElementById('uploadForm');
    if (form) {
        form.addEventListener('submit', function () {
            var button = form.querySelector('button[type=submit]');
            if (button) {
                button.disabled = true;
                button.textContent = 'Uploading, validating and encrypting. Please wait...';
            }
        });
    }
});