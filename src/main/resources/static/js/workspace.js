import {validation} from './validation.js';
import {api} from './api.js';
import {connectChat} from './chat-client.js';
import {initReceiptReview} from './receipt-review.js';

const $ = id => document.getElementById(id);
const state = {
    bases: [],
    conversations: [],
    kb: null,
    conversation: null,
    connected: false,
    loading: false,
    creating: false,
    uploading: false,
    uploads: new Map(),
    pending: new Map(),
    kbVersion: 0,
    chatVersion: 0,
    dialogKind: null
};
let transport;
const idOf = value => String(value);
const same = (a, b) => a != null && b != null && idOf(a) === idOf(b);
const node = (tag, text, cls) => {
    const el = document.createElement(tag);
    el.textContent = text;
    if (cls) el.className = cls;
    return el;
};

function notice(text = '', error = false) {
    $('notice').textContent = text;
    $('notice').hidden = !text;
    $('notice').dataset.error = error;
}

function report(message, error) {
    notice(message, true);
    console.error(error);
}

function storage(key, value) {
    try {
        if (value !== undefined) localStorage.setItem(key, value); else return localStorage.getItem(key);
    } catch {/* Storage is optional. */
    }
}

function controls() {
    $('newChat').disabled = !validation.canCreateConversation(state);
    $('emptyAction').disabled = state.kb ? !validation.canCreateConversation(state) : state.creating || state.uploading;
    $('conversationHint').textContent = !state.kb ? 'Select a knowledge base first.' : state.kb.readyDocumentCount === 0 ? 'Upload and index a document first.' : state.kb.readyDocumentCount == null ? 'Document readiness is verified by the server, if supported.' : '';
    $('uploadFields').disabled = !validation.canUpload(state);
    $('upload').disabled = !validation.canUpload(state) || !!fileError() || !$('language').value;
    $('uploadSpinner').hidden = $('uploadProgress').hidden = !state.uploading;
    $('uploadLabel').textContent = state.uploading ? 'Uploading…' : 'Upload document';
    $('uploadForm').setAttribute('aria-busy', String(state.uploading));
    $('kb').disabled = state.creating || state.uploading;
    $('newKb').disabled = state.creating || state.uploading;
    $('reloadKb').disabled = state.creating || state.uploading;
    const ready = !!state.kb && !!state.conversation && state.kb.readyDocumentCount !== 0 && !state.loading && state.connected;
    $('question').disabled = !ready;
    $('send').disabled = !validation.canSend(state, $('question').value);
    $('composerHint').textContent = !state.conversation ? 'Select a conversation to ask a question.' : !state.connected ? 'Chat disconnected. Reconnecting…' : state.loading ? 'Loading conversation…' : 'Enter to send · Shift + Enter for a new line';
    const waiting = state.conversation && state.pending.has(idOf(state.conversation.id));
    $('pending').hidden = !waiting;
    $('pending').textContent = waiting ? 'AI is preparing an answer…' : '';
}

function empty() {
    const hasMessages = $('messages').childElementCount > 0;
    $('empty').hidden = hasMessages;
    $('emptyTitle').textContent = state.loading ? 'Loading conversation…' : state.conversation ? 'What would you like to know?' : state.kb ? 'Start exploring your documents.' : 'Your documents, in conversation.';
    $('emptyText').textContent = state.loading ? 'Retrieving your messages.' : state.conversation ? 'Ask a question about this knowledge base.' : state.kb ? 'Upload a document in Documents, then create a conversation.' : 'Create or select a knowledge base to get started.';
    $('emptyAction').hidden = !!state.conversation || state.loading;
    $('emptyAction').textContent = state.kb ? 'New conversation' : 'Create knowledge base';
}

function renderConversations() {
    $('conversations').replaceChildren();
    if (!state.conversations.length) {
        $('conversations').append(node('p', state.kb ? 'No conversations yet.' : 'Select a knowledge base.', 'muted small'));
        return;
    }
    for (const conversation of state.conversations) {
        const button = node('button', conversation.title || 'Untitled conversation', 'conversation');
        button.type = 'button';
        button.setAttribute('aria-current', String(same(conversation.id, state.conversation?.id)));
        const date = new Date(conversation.createdAt);
        if (conversation.createdAt && !Number.isNaN(date.getTime())) button.append(node('small', date.toLocaleDateString()));
        button.addEventListener('click', () => {
            selectConversation(conversation);
            if (mobile.matches) setNav(false);
        });
        $('conversations').append(button);
    }
}

function renderUploads() {
    $('documentContext').textContent = state.kb ? `Upload documents to ${state.kb.name}.` : 'Select a knowledge base to upload documents.';
    const entries = state.uploads.get(idOf(state.kb?.id)) || [];
    $('uploads').replaceChildren(...(entries.length ? entries.map(uploadItem) : [node('p', 'No uploads this session.', 'muted')]));
}

// Pipeline progress of one uploaded document: label and bar position per state reported by the server.
const INGESTION_STEPS = {
    QUEUED: ['Queued…', 10],
    EXTRACTING: ['Extracting text…', 40],
    CLASSIFYING: ['Classifying document…', 55],
    INDEXING: ['Indexing…', 75],
    COMPLETED: ['Ready to ask about', 100],
    FAILED: ['Failed', 100],
    TIMEOUT: ['Still processing. Use Refresh collections to check later.', 75],
    UNKNOWN: ['Status unavailable. Restart the app if you just updated it, then use Refresh collections.', 50]
};
const isActive = entry => entry.state in INGESTION_STEPS && !['COMPLETED', 'FAILED', 'TIMEOUT', 'UNKNOWN'].includes(entry.state);

function uploadItem(entry) {
    const [label, percent] = INGESTION_STEPS[entry.state] || INGESTION_STEPS.QUEUED;
    const item = document.createElement('div');
    item.className = 'upload-item';
    item.dataset.state = entry.state;
    const head = node('div', '', 'upload-head');
    const icon = node('span', entry.state === 'COMPLETED' ? '✓' : entry.state === 'FAILED' ? '✕' : '', isActive(entry) ? 'spinner' : 'state-icon');
    icon.setAttribute('aria-hidden', 'true');
    head.append(icon, node('span', entry.name, 'upload-name'));
    const bar = node('div', '', 'progress');
    bar.setAttribute('role', 'progressbar');
    bar.setAttribute('aria-label', `Processing ${entry.name}`);
    bar.setAttribute('aria-valuenow', String(percent));
    const fill = document.createElement('span');
    fill.style.width = `${percent}%`;
    fill.className = isActive(entry) ? 'moving' : '';
    bar.append(fill);
    const text = entry.state === 'FAILED' && entry.error ? `Failed: ${entry.error}` : entry.state === 'UNKNOWN' && entry.problem ? `${label} (${entry.problem})` : label;
    item.append(head, bar, node('p', text, 'small upload-state'));
    return item;
}

function setUploadStatus(text, tone = '') {
    $('uploadStatus').textContent = text;
    $('uploadStatus').dataset.tone = tone;
}

function resetChat() {
    state.chatVersion++;
    state.conversation = null;
    state.loading = false;
    $('messages').replaceChildren();
    $('question').value = '';
    $('chatTitle').textContent = state.kb ? 'No conversation selected' : 'Welcome to HexaDocs';
    empty();
    controls();
}

// Ingestion runs asynchronously after an upload. Poll the document's own ingestion status until the pipeline reaches
// COMPLETED or FAILED, then refresh the knowledge bases so the ready document count is current. Gives up after a
// timeout, for example when the server is unreachable or the pipeline is stuck.
const INGESTION_POLL_MS = 1500;
const INGESTION_POLL_TIMEOUT_MS = 5 * 60 * 1000;

function trackIngestion(entry, kbId, baseline) {
    const deadline = Date.now() + INGESTION_POLL_TIMEOUT_MS;
    let failures = 0;
    const tick = async () => {
        try {
            const status = await api.ingestion(entry.documentId);
            entry.state = status.state;
            entry.error = status.error;
            entry.problem = null;
            failures = 0;
        } catch (error) {
            console.error(error);
            failures++;
            // The status could not be read. Fall back to the ready document count, so a finished job is still noticed.
            await loadBases();
            const kb = state.bases.find(b => same(b.id, kbId));
            if (kb && kb.readyDocumentCount > baseline) entry.state = 'COMPLETED';
            else if (failures >= 3) {
                entry.state = 'UNKNOWN';
                entry.problem = error.message;
            }
        }
        renderUploads();
        if (entry.state === 'COMPLETED' || entry.state === 'FAILED') {
            if (!state.uploading) {
                if (entry.state === 'COMPLETED') setUploadStatus(`${entry.name} is indexed and ready. You can now ask questions about it.`, 'success');
                else setUploadStatus(`Processing ${entry.name} failed: ${entry.error || 'unknown error'}`, 'error');
            }
            if (entry.state === 'COMPLETED') await loadBases();
            return;
        }
        if (Date.now() < deadline) setTimeout(tick, INGESTION_POLL_MS);
        else {
            entry.state = 'TIMEOUT';
            renderUploads();
        }
    };
    setTimeout(tick, 500);
}

async function loadBases() {
    try {
        const bases = await api.knowledgeBases();
        state.bases = bases;
        if (state.kb) state.kb = bases.find(b => same(b.id, state.kb.id)) || state.kb;
        $('kb').replaceChildren(new Option('Select a knowledge base', ''), ...bases.map(b => new Option(b.name, b.id)));
        $('kb').value = state.kb ? idOf(state.kb.id) : '';
        controls();
    } catch (error) {
        report('Could not load knowledge bases. Use Refresh collections to retry.', error);
    }
}

async function selectBase(id) {
    const version = ++state.kbVersion;
    state.kb = state.bases.find(b => same(b.id, id)) || null;
    state.conversations = [];
    notice();
    resetChat();
    renderConversations();
    renderUploads();
    setUploadStatus('');
    $('uploadForm').reset();
    fileChanged();
    $('chatKb').textContent = state.kb?.name || 'Workspace';
    if (!state.kb) return;
    try {
        const conversations = await api.conversations(state.kb.id);
        if (version !== state.kbVersion) return;
        state.conversations = conversations;
        renderConversations();
        const saved = storage(`activeConversation:${state.kb.id}`);
        const previous = conversations.find(c => same(c.id, saved));
        if (previous && !state.conversation) await selectConversation(previous);
    } catch (error) {
        if (version === state.kbVersion) report('Could not load conversations. Reselect the collection to retry.', error);
    }
}

async function selectConversation(conversation) {
    const version = ++state.chatVersion;
    state.conversation = conversation;
    state.loading = true;
    $('messages').replaceChildren();
    $('question').value = '';
    $('chatTitle').textContent = conversation.title || 'Conversation';
    notice();
    renderConversations();
    empty();
    controls();
    try {
        const data = await api.messages(conversation.id);
        if (version !== state.chatVersion) return;
        const messages = Array.isArray(data) ? data : data.messages || [];
        const live = [...$('messages').children];
        $('messages').replaceChildren();
        for (const message of messages) append(message.content, String(message.role || message.type).toLowerCase() === 'user' ? 'user' : 'assistant');
        for (const el of live) {
            if (!messages.some(m => m.content === el.querySelector('p')?.textContent && String(m.role || m.type).toLowerCase() !== 'user')) $('messages').append(el);
        }
        storage(`activeConversation:${state.kb.id}`, idOf(conversation.id));
    } catch (error) {
        if (version === state.chatVersion) {
            report('Could not load conversation. Select it again to retry.', error);
            state.conversation = null;
            renderConversations();
        }
    } finally {
        if (version === state.chatVersion) {
            state.loading = false;
            empty();
            controls();
        }
    }
}

function append(text, role) {
    const row = node('article', '', 'message ' + role);
    row.append(node('strong', role === 'user' ? 'You' : 'HexaDocs AI'), node('p', String(text ?? '')));
    $('messages').append(row);
    empty();
    $('chat').scrollTop = $('chat').scrollHeight;
}

function openCreate(kind) {
    if (state.creating || state.uploading || kind === 'conversation' && !validation.canCreateConversation(state)) return;
    state.dialogKind = kind;
    $('dialogTitle').textContent = kind === 'kb' ? 'Create knowledge base' : 'New conversation';
    $('dialogDescription').textContent = kind === 'kb' ? 'Group related documents in a collection.' : `Start a conversation in ${state.kb.name}.`;
    $('createName').value = '';
    $('dialogError').textContent = '';
    $('createDialog').showModal();
    $('createName').focus();
}

async function create(event) {
    event.preventDefault();
    if (state.creating || state.uploading || state.dialogKind === 'conversation' && !validation.canCreateConversation(state)) return;
    const name = $('createName').value.trim();
    if (!name) {
        $('dialogError').textContent = 'Enter a name.';
        return;
    }
    state.creating = true;
    $('create').disabled = $('cancel').disabled = true;
    controls();
    try {
        if (state.dialogKind === 'kb') {
            const created = await api.createKnowledgeBase(name);
            // The create response only carries the id, so load the full knowledge base (name, readiness) from the list.
            await loadBases();
            $('kb').value = idOf(created.id);
            $('createDialog').close();
            await selectBase(created.id);
        } else {
            const conversation = await api.createConversation(state.kb.id, name);
            state.conversations.unshift(conversation);
            $('createDialog').close();
            await selectConversation(conversation);
        }
    } catch (error) {
        $('dialogError').textContent = `Creation failed (${error.message}). Please try again.`;
        console.error(error);
    } finally {
        state.creating = false;
        $('create').disabled = $('cancel').disabled = false;
        controls();
    }
}

function fileError() {
    return validation.fileError($('file').files[0], Number($('uploadForm').dataset.maxBytes) || 0);
}

function fileChanged() {
    const file = $('file').files[0];
    $('fileName').textContent = file ? file.name : 'No file selected';
    const error = file ? fileError() : '';
    $('file').setCustomValidity(error);
    $('fileError').textContent = error;
    controls();
}

async function upload(event) {
    event.preventDefault();
    if (!validation.canUpload(state)) return;
    const file = $('file').files[0];
    if (fileError() || !$('language').value) {
        setUploadStatus(fileError() || 'Choose a document language.', 'error');
        return;
    }
    const name = $('docName').value.trim() || file.name;
    const kb = state.kb;
    const data = new FormData();
    data.append('file', file);
    data.append('name', name);
    data.append('knowledgeBaseId', kb.id);
    data.append('language', $('language').value);
    state.uploading = true;
    controls();
    setUploadStatus('Uploading and checking the file, please wait…', 'progress');
    try {
        const result = await api.upload(data);
        const key = idOf(kb.id);
        const entry = {name, documentId: result.documentId, state: 'QUEUED', error: null};
        state.uploads.set(key, [...(state.uploads.get(key) || []), entry]);
        setUploadStatus('Upload completed. Processing continues in the background. Watch the progress below.', 'progress');
        $('uploadForm').reset();
        fileChanged();
        renderUploads();
        trackIngestion(entry, kb.id, kb.readyDocumentCount ?? 0);
    } catch (error) {
        setUploadStatus(`Upload failed (${error.message}). Your selection is retained; try again.`, 'error');
        console.error(error);
    } finally {
        state.uploading = false;
        controls();
    }
}

function send(event) {
    event.preventDefault();
    const question = $('question').value.trim();
    if (!validation.canSend(state, question)) return;
    const id = state.conversation.id;
    try {
        transport.send(id, question);
        append(question, 'user');
        $('question').value = '';
        const timer = setTimeout(() => {
            state.pending.delete(idOf(id));
            if (same(state.conversation?.id, id)) {
                notice('No answer received yet. Check the conversation history before retrying.', true);
                controls();
            }
        }, 90000);
        state.pending.set(idOf(id), timer);
        controls();
    } catch (error) {
        report('Message could not be sent. Your draft is retained.', error);
    }
}

const mobile = matchMedia('(max-width:700px)');
const compact = matchMedia('(max-width:1050px)');

function setNav(open) {
    $('navigation').hidden = !open;
    $('navToggle').setAttribute('aria-expanded', String(open));
}

function setDocs(open) {
    $('documents').hidden = !open;
    $('workspace').classList.toggle('docs-closed', !open);
    $('docsToggle').setAttribute('aria-expanded', String(open));
}

function layout() {
    setNav(!mobile.matches);
    setDocs(!compact.matches);
}

$('navToggle').onclick = () => {
    const open = $('navigation').hidden;
    setNav(open);
    if (open) setDocs(false);
};
$('docsToggle').onclick = () => {
    const open = $('documents').hidden;
    setDocs(open);
    if (open && mobile.matches) setNav(false);
};
mobile.addEventListener('change', layout);
compact.addEventListener('change', layout);
$('kb').onchange = event => selectBase(event.target.value);
$('reloadKb').onclick = loadBases;
$('newKb').onclick = () => openCreate('kb');
$('newChat').onclick = () => openCreate('conversation');
$('emptyAction').onclick = () => openCreate(state.kb ? 'conversation' : 'kb');
$('cancel').onclick = () => $('createDialog').close();
$('createDialog').addEventListener('cancel', event => {
    if (state.creating) event.preventDefault();
});
$('createForm').onsubmit = create;
$('uploadForm').onsubmit = upload;
$('file').onchange = fileChanged;
$('language').onchange = controls;
for (const type of ['dragover', 'dragleave', 'drop']) $('dropzone').addEventListener(type, event => {
    event.preventDefault();
    $('dropzone').classList.toggle('drag', type === 'dragover' && !state.uploading && !!state.kb);
    if (type === 'drop' && validation.canUpload(state)) {
        if (event.dataTransfer.files.length !== 1) {
            setUploadStatus('Choose one file at a time.', 'error');
            return;
        }
        $('file').files = event.dataTransfer.files;
        fileChanged();
    }
});
$('composer').onsubmit = send;
$('question').oninput = controls;
$('question').onkeydown = event => {
    if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
        event.preventDefault();
        $('composer').requestSubmit();
    }
};
initReceiptReview(() => state.kb?.id);
layout();
empty();
controls();
renderConversations();
renderUploads();
loadBases();
transport = connectChat({
    onStatus(connected) {
        state.connected = connected;
        $('connection').textContent = connected ? 'Connected' : 'Disconnected';
        $('connection').dataset.connected = connected;
        controls();
    }, onAnswer(id, answer) {
        clearTimeout(state.pending.get(id));
        state.pending.delete(id);
        if (same(state.conversation?.id, id)) append(answer, 'assistant');
        controls();
    }, onError: message => notice(message, true)
});
