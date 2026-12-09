document.addEventListener('DOMContentLoaded', function () {
    // Company accounts need a company name; individuals can give an optional organization instead.
    var kinds = document.querySelectorAll('input[name=accountKind]');
    var companyField = document.getElementById('companyField');
    var organizationField = document.getElementById('organizationField');

    function update() {
        var isCompany = false;
        kinds.forEach(function (radio) {
            if (radio.checked && radio.value === 'COMPANY') { isCompany = true; }
        });
        if (companyField) { companyField.classList.toggle('hidden', !isCompany); }
        if (organizationField) { organizationField.classList.toggle('hidden', isCompany); }
    }

    kinds.forEach(function (radio) { radio.addEventListener('change', update); });
    update();
});