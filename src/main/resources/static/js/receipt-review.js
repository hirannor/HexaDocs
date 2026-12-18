import {api} from './api.js';

// Review view for extracted receipts: list the ones that need attention, correct their data, change line categories
// and decide suspected duplicates. Server data is rendered with textContent or element values only.
const $ = id => document.getElementById(id);
const NUMBER = /^-?\d+(?:[.,]\d+)?$/;
const TIME = /^\d{2}:\d{2}(?::\d{2})?$/;
const FIELDS = [
    ['description', 'Description', 'text'],
    ['quantity', 'Qty', 'decimal'],
    ['unitPrice', 'Unit price', 'decimal'],
    ['discount', 'Discount', 'decimal'],
    ['lineTotal', 'Line total', 'decimal']
];

const node = (tag, text, cls) => {
    const el = document.createElement(tag);
    if (text != null) el.textContent = text;
    if (cls) el.className = cls;
    return el;
};

function amount(value, label) {
    const text = value.trim();
    if (!text) return null;
    if (!NUMBER.test(text)) throw new Error(`${label} must be a number.`);
    return Number(text.replace(',', '.'));
}

export function initReceiptReview(activeKnowledgeBaseId) {
    const state = {categories: [], receipts: [], current: null, dirty: false, busy: false};

    function status(text = '', error = false) {
        $('receiptStatus').textContent = text;
        $('receiptStatus').dataset.error = error;
    }

    async function guarded(action) {
        if (state.busy) return;
        state.busy = true;
        controls();
        try {
            await action();
        } catch (error) {
            status(error.message, true);
        } finally {
            state.busy = false;
            controls();
        }
    }

    function controls() {
        const receipt = state.current;
        $('receiptSave').disabled = state.busy || !receipt;
        $('receiptAddLine').disabled = state.busy || !receipt;
        $('receiptRefresh').disabled = state.busy;
        $('receiptValidation').disabled = $('receiptDuplicate').disabled = $('receiptActiveOnly').disabled = state.busy;
        const suspected = receipt?.duplicateStatus === 'SUSPECTED';
        $('receiptConfirm').hidden = $('receiptDismiss').hidden = !suspected;
        $('receiptConfirm').disabled = $('receiptDismiss').disabled = state.busy || state.dirty;
        for (const select of $('receiptItems').querySelectorAll('select')) {
            select.disabled = state.busy || state.dirty || select.dataset.lineNumber === '';
        }
        $('receiptDirtyHint').hidden = !state.dirty;
    }

    function markDirty() {
        state.dirty = true;
        controls();
    }

    function categorySelect(item) {
        const select = document.createElement('select');
        select.setAttribute('aria-label', 'Category');
        select.dataset.lineNumber = item?.categoryCode ? String(item.lineNumber) : '';
        if (!item?.categoryCode) {
            select.append(new Option(item ? 'Not categorized' : 'Set after saving', ''));
            return select;
        }
        const codes = state.categories.map(category => category.code);
        for (const category of state.categories) select.append(new Option(category.name, category.code));
        if (!codes.includes(item.categoryCode)) select.append(new Option(item.categoryCode, item.categoryCode));
        select.value = item.categoryCode;
        select.onchange = () => guarded(async () => {
            show(await api.changeReceiptCategory(state.current.id, item.lineNumber, select.value));
            status('Category saved. Later receipts use it for the same product name.');
            await loadList(false);
        });
        return select;
    }

    function addRow(item) {
        const row = document.createElement('tr');
        row.append(node('td', item ? String(item.lineNumber) : '+', 'muted'));
        for (const [key, label, mode] of FIELDS) {
            const input = document.createElement('input');
            input.dataset.field = key;
            input.setAttribute('aria-label', label);
            if (mode === 'decimal') input.inputMode = 'decimal';
            input.value = item?.[key] ?? '';
            input.oninput = markDirty;
            const cell = document.createElement('td');
            cell.append(input);
            row.append(cell);
        }
        const category = document.createElement('td');
        category.append(categorySelect(item));
        if (item?.productName) category.append(node('div', item.productName, 'muted small'));
        row.append(category);
        const remove = node('button', 'Remove', 'secondary');
        remove.type = 'button';
        remove.onclick = () => {
            row.remove();
            markDirty();
        };
        const cell = document.createElement('td');
        cell.append(remove);
        row.append(cell);
        $('receiptItems').append(row);
    }

    function show(receipt) {
        state.current = receipt;
        state.dirty = false;
        $('receiptForm').hidden = false;
        $('receiptMeta').textContent = `Validation: ${receipt.validationStatus} · Duplicate: ${receipt.duplicateStatus}${receipt.duplicateOf ? ` of ${receipt.duplicateOf}` : ''} · ${receipt.reviewed ? `Reviewed ${new Date(receipt.reviewedAt).toLocaleString()}` : 'Not reviewed'}`;
        $('receiptFindings').replaceChildren(...receipt.validationFindings.map(finding => node('li', `${finding.lineNumber ? `Line ${finding.lineNumber}: ` : ''}${finding.message}`)));
        $('receiptMerchant').value = receipt.merchantName ?? '';
        $('receiptDate').value = receipt.purchaseDate ?? '';
        $('receiptTime').value = receipt.purchaseTime ? receipt.purchaseTime.slice(0, 8) : '';
        $('receiptCurrency').value = receipt.currency ?? '';
        $('receiptTotal').value = receipt.total ?? '';
        $('receiptItems').replaceChildren();
        receipt.lineItems.forEach(addRow);
        const extras = [...receipt.adjustments.map(a => `${a.description ?? 'Adjustment'}: ${a.amount}`), ...receipt.taxes.map(t => `${t.label ?? 'Tax'}${t.rate != null ? ` ${t.rate}%` : ''}: ${t.amount}`)];
        $('receiptExtras').textContent = extras.length ? `Adjustments and taxes (not editable): ${extras.join(' · ')}` : '';
        controls();
    }

    function collect() {
        const currency = $('receiptCurrency').value.trim().toUpperCase();
        if (currency && !/^[A-Z]{3}$/.test(currency)) throw new Error('Currency must be a 3-letter code, for example EUR.');
        const time = $('receiptTime').value.trim();
        if (time && !TIME.test(time)) throw new Error('Time must be HH:mm.');
        const lineItems = [...$('receiptItems').rows].map((row, index) => {
            const value = key => row.querySelector(`[data-field="${key}"]`).value;
            const description = value('description').trim();
            if (!description) throw new Error(`Line ${index + 1} needs a description.`);
            return {
                description,
                quantity: amount(value('quantity'), `Line ${index + 1} quantity`),
                unitPrice: amount(value('unitPrice'), `Line ${index + 1} unit price`),
                discount: amount(value('discount'), `Line ${index + 1} discount`),
                lineTotal: amount(value('lineTotal'), `Line ${index + 1} line total`)
            };
        });
        return {
            merchantName: $('receiptMerchant').value.trim() || null,
            purchaseDate: $('receiptDate').value || null,
            purchaseTime: time || null,
            currency: currency || null,
            total: amount($('receiptTotal').value, 'Total'),
            lineItems
        };
    }

    function renderList() {
        $('receiptList').replaceChildren();
        if (!state.receipts.length) $('receiptList').append(node('p', 'No receipts match.', 'muted small'));
        for (const receipt of state.receipts) {
            const button = node('button', null, 'receipt-entry secondary');
            button.type = 'button';
            button.setAttribute('aria-current', String(state.current?.id === receipt.id));
            button.append(node('strong', receipt.merchantName || 'Unknown merchant'));
            button.append(node('small', `${receipt.purchaseDate ?? 'no date'} · ${receipt.total ?? '—'} ${receipt.currency ?? ''}`));
            button.append(node('small', `${receipt.validationStatus} · ${receipt.duplicateStatus}${receipt.reviewed ? ' · reviewed' : ''}`, 'muted'));
            button.onclick = () => guarded(async () => {
                show(await api.receipt(receipt.id));
                status('');
                renderList();
            });
            $('receiptList').append(button);
        }
    }

    async function loadList(clear = true) {
        if (clear) status('Loading…');
        state.receipts = await api.receipts({
            knowledgeBaseId: $('receiptActiveOnly').checked ? activeKnowledgeBaseId() : '',
            validationStatus: $('receiptValidation').value,
            duplicateStatus: $('receiptDuplicate').value
        });
        renderList();
        if (clear) status(`${state.receipts.length} receipt${state.receipts.length === 1 ? '' : 's'}.`);
    }

    $('receiptsOpen').onclick = () => {
        $('receiptActiveOnly').checked = !!activeKnowledgeBaseId();
        $('receiptDialog').showModal();
        guarded(async () => {
            if (!state.categories.length) state.categories = await api.receiptCategories();
            await loadList();
        });
    };
    $('receiptClose').onclick = () => $('receiptDialog').close();
    $('receiptRefresh').onclick = () => guarded(loadList);
    $('receiptValidation').onchange = $('receiptDuplicate').onchange = $('receiptActiveOnly').onchange = () => guarded(loadList);
    for (const id of ['receiptMerchant', 'receiptDate', 'receiptTime', 'receiptCurrency', 'receiptTotal']) $(id).oninput = markDirty;
    $('receiptAddLine').onclick = () => {
        addRow(null);
        markDirty();
    };
    $('receiptForm').onsubmit = event => {
        event.preventDefault();
        guarded(async () => {
            const body = collect();
            show(await api.correctReceipt(state.current.id, body));
            status(`Saved. Validation: ${state.current.validationStatus}.`);
            await loadList(false);
        });
    };
    $('receiptConfirm').onclick = () => guarded(async () => {
        show(await api.confirmReceiptDuplicate(state.current.id));
        status('Confirmed as a duplicate. It is no longer counted.');
        await loadList(false);
    });
    $('receiptDismiss').onclick = () => guarded(async () => {
        show(await api.dismissReceiptDuplicate(state.current.id));
        status('Dismissed. The receipt is kept as a purchase of its own.');
        await loadList(false);
    });
}
