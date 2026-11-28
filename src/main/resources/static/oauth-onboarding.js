const newAccountTab = document.getElementById('newAccountTab');
const linkAccountTab = document.getElementById('linkAccountTab');
const newAccountForm = document.getElementById('newAccountForm');
const linkAccountForm = document.getElementById('linkAccountForm');

try {
    if (sessionStorage.getItem('kakaoLinkRequested') === 'true') selectAccountMode(true);
    sessionStorage.removeItem('kakaoLinkRequested');
} catch (_) {}

function selectAccountMode(linking) {
    document.getElementById('newAccountPanel').hidden = linking;
    document.getElementById('linkAccountPanel').hidden = !linking;
    newAccountTab.classList.toggle('active', !linking);
    linkAccountTab.classList.toggle('active', linking);
    newAccountTab.setAttribute('aria-selected', String(!linking));
    linkAccountTab.setAttribute('aria-selected', String(linking));
    document.getElementById('msg').className = 'msg';
}

newAccountTab.addEventListener('click', () => selectAccountMode(false));
linkAccountTab.addEventListener('click', () => selectAccountMode(true));
[newAccountTab, linkAccountTab].forEach(tab => tab.addEventListener('keydown', event => {
    if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return;
    event.preventDefault();
    const linking = event.key === 'End' || (event.key !== 'Home' && tab === newAccountTab);
    selectAccountMode(linking);
    (linking ? linkAccountTab : newAccountTab).focus();
}));

async function completeAccount(form, url, body) {
    const button = form.querySelector('button[type="submit"]');
    button.disabled = true;
    try {
        const user = await api('POST', url, body);
        location.replace(user.sessionRole === 'TEACHER' ? '/admin.html' : '/member.html');
    } catch (error) {
        showMessage('msg', error.message, 'error');
        button.disabled = false;
    }
}

newAccountForm.addEventListener('submit', event => {
    event.preventDefault();
    completeAccount(newAccountForm, '/api/auth/kakao/signup', {
        name: document.getElementById('profileName').value.trim(),
        phone: document.getElementById('profilePhone').value.trim()
    });
});

linkAccountForm.addEventListener('submit', event => {
    event.preventDefault();
    completeAccount(linkAccountForm, '/api/auth/kakao/link', {
        loginId: document.getElementById('existingLoginId').value.trim(),
        password: document.getElementById('existingPassword').value
    });
});

document.getElementById('cancelOnboarding').addEventListener('click', logout);

(async () => {
    try {
        const pending = await api('GET', '/api/auth/kakao/pending');
        document.getElementById('profileName').value = pending.nickname || '';
        document.querySelectorAll('button[type="submit"]').forEach(button => { button.disabled = false; });
    } catch (_) {
        try {
            const user = await api('GET', '/api/auth/me');
            location.replace(user.sessionRole === 'TEACHER' ? '/admin.html' : '/member.html');
        } catch (_) {
            location.replace('/index.html?oauthError=expired');
        }
    }
})();
