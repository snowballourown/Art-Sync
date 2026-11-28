/* ============================================
   BBIBBIART 공통 자바스크립트
   - REST API 호출 헬퍼
   - 상태 라벨, 날짜 포맷 등 공용 유틸
   ============================================ */

/**
 * REST API 호출 헬퍼.
 * 성공 시 응답 본문(JSON)을 반환, 실패 시 서버 메시지로 Error 를 던진다.
 */
let csrfRequest = null;

async function loadCsrf() {
    if (!csrfRequest) {
        csrfRequest = fetch('/api/auth/csrf', { credentials: 'same-origin', cache: 'no-store' })
            .then(async response => {
                if (!response.ok) throw new Error('보안 정보를 불러오지 못했어요. 다시 시도해 주세요.');
                return response.json();
            }).catch(error => {
                csrfRequest = null;
                throw error;
            });
    }
    return csrfRequest;
}

async function api(method, url, body) {
    method = method.toUpperCase();
    const options = {
        method: method,
        headers: {},
        credentials: 'same-origin',
        cache: 'no-store'
    };
    if (!['GET', 'HEAD', 'OPTIONS'].includes(method)) {
        const csrf = await loadCsrf();
        options.headers[csrf.headerName] = csrf.token;
    }
    if (body !== undefined && body !== null) {
        options.headers['Content-Type'] = 'application/json';
        options.body = JSON.stringify(body);
    }
    const res = await fetch(url, options);
    const text = await res.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch (_) {}
    if (res.status === 403 || (res.ok && method === 'POST' && [
        '/api/auth/login', '/api/auth/logout', '/api/auth/kakao/signup', '/api/auth/kakao/link'
    ].includes(url))) {
        csrfRequest = null;
    }
    if (!res.ok) {
        const message = (data && data.message) ? data.message : ('오류가 발생했어요 (' + res.status + ')');
        throw new Error(message);
    }
    return data;
}

/** 로그인 상태 확인. 안 되어 있으면 로그인 페이지로 보낸다. 되어 있으면 사용자 정보 반환. */
async function requireLogin(expectedRole) {
    try {
        const user = await api('GET', '/api/auth/me');
        if (expectedRole && user.sessionRole !== expectedRole) {
            // 세션 역할이 맞지 않으면 알맞은 페이지로
            location.href = (user.sessionRole === 'TEACHER') ? 'admin.html' : 'member.html';
            return null;
        }
        initKakaoAccountAction().catch(() => {});
        return user;
    } catch (e) {
        location.href = 'index.html';
        return null;
    }
}

async function logout() {
    try {
        await api('POST', '/api/auth/logout');
        location.href = 'index.html';
    } catch (e) {
        window.alert(e.message);
    }
}

async function initKakaoAccountAction() {
    const right = document.querySelector('.app-header .right');
    if (!right || document.getElementById('kakaoAccountAction')) return;
    const providers = await api('GET', '/api/auth/providers');
    if (!providers.kakao) return;
    const status = await api('GET', '/api/auth/kakao/status');
    if (status.linked) return;
    const link = document.createElement('a');
    link.id = 'kakaoAccountAction';
    link.className = 'btn-small btn-sub kakao-account-action';
    link.href = '/oauth2/authorization/kakao';
    link.textContent = '카카오 연결';
    link.addEventListener('click', () => {
        try { sessionStorage.setItem('kakaoLinkRequested', 'true'); } catch (_) {}
    });
    right.appendChild(link);
    right.closest('.app-header').classList.add('has-kakao-action');
}

/* ---------- 표시용 라벨 ---------- */

function reservationStatusLabel(status) {
    switch (status) {
        case 'REQUESTED': return '요청중';
        case 'CONFIRMED': return '확정';
        case 'REJECTED':  return '거절됨';
        case 'CANCELLED': return '취소됨';
        default: return status;
    }
}

function reservationStatusClass(status) {
    return 'st-' + status.toLowerCase();
}

function slotStatusLabel(status) {
    switch (status) {
        case 'AVAILABLE': return '예약가능';
        case 'FULL':      return '정원참';
        case 'CLOSED':    return '마감';
        default: return status;
    }
}

function slotStatusClass(status) {
    return 'st-' + status.toLowerCase();
}

/* ---------- 날짜 / 시간 포맷 ---------- */

/** "2026-05-20" -> "5월 20일" */
function formatDate(isoDate) {
    if (!isoDate) return '';
    const parts = isoDate.split('-');
    return Number(parts[1]) + '월 ' + Number(parts[2]) + '일';
}

/** "14:00:00" -> "14:00" */
function formatTime(isoTime) {
    if (!isoTime) return '';
    return isoTime.substring(0, 5);
}

/** "2026-05-15T13:20:30" -> "5/15 13:20" */
function formatDateTime(iso) {
    if (!iso) return '';
    const d = new Date(iso);
    if (isNaN(d)) return iso;
    return (d.getMonth() + 1) + '/' + d.getDate() + ' '
        + String(d.getHours()).padStart(2, '0') + ':'
        + String(d.getMinutes()).padStart(2, '0');
}

/** 오늘 날짜를 YYYY-MM-DD 로 */
function todayIso() {
    const d = new Date();
    return d.getFullYear() + '-'
        + String(d.getMonth() + 1).padStart(2, '0') + '-'
        + String(d.getDate()).padStart(2, '0');
}

/** 메시지 박스 표시 (type: 'ok' | 'error') */
function showMessage(elementId, text, type) {
    const el = document.getElementById(elementId);
    el.textContent = text;
    el.className = 'msg show ' + (type || 'ok');
    if (type === 'ok') {
        setTimeout(() => { el.className = 'msg'; }, 3000);
    }
}

/* ---------- 홈 화면 바로가기 ---------- */

let deferredInstallPrompt = null;

window.addEventListener('beforeinstallprompt', event => {
    event.preventDefault();
    deferredInstallPrompt = event;
    updateInstallShortcutButton();
});

window.addEventListener('appinstalled', () => {
    deferredInstallPrompt = null;
    updateInstallShortcutButton();
});

document.addEventListener('DOMContentLoaded', () => {
    initInstallShortcut();
    registerServiceWorker();
});

function isStandaloneApp() {
    return window.matchMedia('(display-mode: standalone)').matches || window.navigator.standalone === true;
}

function isIOSDevice() {
    return /iphone|ipad|ipod/i.test(navigator.userAgent)
        || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
}

function isAndroidDevice() {
    return /android/i.test(navigator.userAgent);
}

function isInAppBrowser() {
    return /kakaotalk|naver|instagram|fb_iab|fban|line|wv/i.test(navigator.userAgent);
}

function initInstallShortcut() {
    const header = document.querySelector('.app-header');
    if (!header || isStandaloneApp()) return;

    let right = header.querySelector('.right');
    if (!right) {
        right = document.createElement('div');
        right.className = 'right';
        header.appendChild(right);
    }

    if (document.getElementById('installShortcutBtn')) return;

    const button = document.createElement('button');
    button.id = 'installShortcutBtn';
    button.type = 'button';
    button.className = 'install-shortcut-btn';
    button.title = '홈 화면에 추가';
    button.innerHTML = '<span class="install-shortcut-icon" aria-hidden="true">+</span><span class="install-shortcut-label">홈 추가</span>';
    button.addEventListener('click', installShortcut);
    right.insertBefore(button, right.firstChild);

    updateInstallShortcutButton();
}

function updateInstallShortcutButton() {
    const button = document.getElementById('installShortcutBtn');
    if (!button) return;
    button.style.display = isStandaloneApp() ? 'none' : 'inline-flex';
    button.classList.toggle('install-ready', !!deferredInstallPrompt);
    const label = button.querySelector('.install-shortcut-label');
    if (label) label.textContent = deferredInstallPrompt ? '앱 설치' : '홈 추가';
    button.title = deferredInstallPrompt ? '앱 설치' : '홈 화면에 추가';
}

async function installShortcut() {
    if (deferredInstallPrompt) {
        const promptEvent = deferredInstallPrompt;
        deferredInstallPrompt = null;
        updateInstallShortcutButton();
        try {
            promptEvent.prompt();
            await promptEvent.userChoice;
        } catch (e) {
            showInstallGuide();
        }
        updateInstallShortcutButton();
        return;
    }
    showInstallGuide();
}

function showInstallGuide() {
    let overlay = document.getElementById('installGuideOverlay');
    if (!overlay) {
        overlay = document.createElement('div');
        overlay.id = 'installGuideOverlay';
        overlay.className = 'install-guide-overlay';
        overlay.innerHTML =
            '<div class="install-guide-modal" role="dialog" aria-modal="true" aria-labelledby="installGuideTitle">' +
                '<div class="install-guide-mark">BB</div>' +
                '<div id="installGuideTitle" class="install-guide-title">홈 화면에 추가</div>' +
                '<div id="installGuideText" class="install-guide-text"></div>' +
                '<ol id="installGuideSteps" class="install-guide-steps"></ol>' +
                '<div id="installGuideNotice" class="install-guide-notice"></div>' +
                '<button type="button" class="btn btn-small install-guide-close">확인</button>' +
            '</div>';
        document.body.appendChild(overlay);
        overlay.querySelector('.install-guide-close').addEventListener('click', closeInstallGuide);
        overlay.addEventListener('click', event => {
            if (event.target === overlay) closeInstallGuide();
        });
    }

    const guide = getInstallGuide();
    document.getElementById('installGuideTitle').textContent = guide.title;
    document.getElementById('installGuideText').textContent = guide.text;

    const steps = document.getElementById('installGuideSteps');
    steps.innerHTML = guide.steps.map(step => '<li>' + step + '</li>').join('');

    const notice = document.getElementById('installGuideNotice');
    notice.textContent = guide.notice || '';
    notice.style.display = guide.notice ? 'block' : 'none';

    overlay.classList.add('show');
}

function getInstallGuide() {
    if (isIOSDevice()) {
        return {
            title: '아이폰 홈 화면 추가',
            text: '아이폰은 버튼으로 바로 추가할 수 없어서 Safari 공유 메뉴를 사용해야 해요.',
            steps: [
                'Safari에서 이 페이지를 열기',
                '하단 공유 버튼 누르기',
                '홈 화면에 추가 선택',
                '오른쪽 위 추가 누르기'
            ],
            notice: isInAppBrowser() ? '카카오톡이나 네이버 앱 안에서 열었다면 Safari로 다시 열어 주세요.' : ''
        };
    }

    if (isAndroidDevice()) {
        return {
            title: '안드로이드 홈 화면 추가',
            text: window.isSecureContext
                ? '설치창이 바로 뜨지 않으면 Chrome 메뉴에서 추가할 수 있어요.'
                : '현재 주소가 HTTPS가 아니라 자동 설치창은 막혀요. Chrome 메뉴로 홈 화면 바로가기를 만들 수 있습니다.',
            steps: [
                'Chrome에서 이 페이지를 열기',
                '오른쪽 위 메뉴(⋮) 누르기',
                '앱 설치 또는 홈 화면에 추가 선택',
                '추가 또는 설치 누르기'
            ],
            notice: !window.isSecureContext
                ? '앱처럼 설치되게 하려면 휴대폰에서도 HTTPS 주소로 접속해야 합니다.'
                : (isInAppBrowser() ? '앱 안 브라우저에서는 설치 메뉴가 안 보일 수 있어요. Chrome으로 열어 주세요.' : '')
        };
    }

    return {
        title: '홈 화면에 추가',
        text: '브라우저 메뉴에서 앱 설치 또는 홈 화면에 추가를 선택해 주세요.',
        steps: [
            '브라우저 메뉴 열기',
            '앱 설치 또는 홈 화면에 추가 선택',
            '추가 또는 설치 누르기'
        ],
        notice: ''
    };
}

function closeInstallGuide() {
    const overlay = document.getElementById('installGuideOverlay');
    if (overlay) overlay.classList.remove('show');
}

function registerServiceWorker() {
    if (!('serviceWorker' in navigator) || !window.isSecureContext) return;
    navigator.serviceWorker.register('./service-worker.js', { scope: './' })
        .then(registration => {
            registration.update();
            return navigator.serviceWorker.ready;
        })
        .then(() => updateInstallShortcutButton())
        .catch(() => {});
}
