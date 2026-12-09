document.addEventListener('DOMContentLoaded', function () {
    // Show which documents are needed for the selected organization type
    var type = document.getElementById('organizationType');
    var hint = document.getElementById('documentHint');
    function showHint() {
        var option = type ? type.options[type.selectedIndex] : null;
        if (hint) { hint.textContent = option ? (option.getAttribute('data-hint') || '') : ''; }
    }
    if (type && hint) {
        type.addEventListener('change', showHint);
        showHint();
    }

    // Show how many documents were chosen
    var input = document.getElementById('documents');
    var label = document.getElementById('documentsLabel');
    if (input && label) {
        input.addEventListener('change', function () {
            var count = input.files.length;
            label.textContent = count === 0 ? 'No file chosen' : (count === 1 ? input.files[0].name : count + ' files selected');
        });
    }

    // The documents are encrypted while they are saved, so tell the user to wait
    var form = document.getElementById('verifyForm');
    if (form) {
        form.addEventListener('submit', function () {
            var button = form.querySelector('button[type=submit]');
            if (button) {
                button.disabled = true;
                button.textContent = 'Validating and encrypting. Please wait...';
            }
        });
    }
});