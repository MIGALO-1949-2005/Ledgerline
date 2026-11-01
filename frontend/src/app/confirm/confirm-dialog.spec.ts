import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ConfirmDialog } from './confirm-dialog';
import { ConfirmService } from './confirm.service';

@Component({
  imports: [ConfirmDialog],
  template: `<app-confirm-dialog />`,
})
class Host {}

const CLOSING = {
  title: "Clôturer l'exercice 2025 ?",
  message: 'Plus aucune écriture ne sera possible en 2025.',
  confirm: 'Clôturer 2025',
};

describe('Fenêtre de confirmation', () => {
  beforeAll(() => {
    // jsdom ne connaît pas encore showModal() / close() : juste de quoi ouvrir et fermer.
    const proto = HTMLDialogElement.prototype as Partial<HTMLDialogElement>;
    proto.showModal ??= function (this: HTMLDialogElement) {
      this.open = true;
    };
    proto.close ??= function (this: HTMLDialogElement) {
      this.open = false;
      this.dispatchEvent(new Event('close'));
    };
  });

  async function setup() {
    TestBed.configureTestingModule({ imports: [Host] });
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    const dialog = el.querySelector('dialog')!;
    const button = (text: string) => [...dialog.querySelectorAll('button')].find((b) => b.textContent?.trim() === text)!;
    return { fixture, dialog, button, confirm: TestBed.inject(ConfirmService) };
  }

  it('stays closed until a page asks', async () => {
    const { dialog } = await setup();
    expect(dialog.open).toBe(false);
    expect(dialog.querySelector('h2')).toBeNull();
  });

  it('asks the question, and the red button answers yes', async () => {
    const { fixture, dialog, button, confirm } = await setup();
    const answer = confirm.ask(CLOSING);
    await fixture.whenStable();
    expect(dialog.open).toBe(true);
    expect(dialog.querySelector('#confirm-title')!.textContent).toBe("Clôturer l'exercice 2025 ?");
    expect(dialog.querySelector('#confirm-message')!.textContent).toContain('Plus aucune écriture');
    expect(button('Clôturer 2025').classList).toContain('danger');
    // Le focus part sur « Annuler », pas sur l'action définitive.
    expect(button('Annuler').hasAttribute('autofocus')).toBe(true);

    button('Clôturer 2025').click();
    await expect(answer).resolves.toBe(true);
    await fixture.whenStable();
    expect(dialog.open).toBe(false);
  });

  it('answers no with « Annuler », and with Échap (the browser closes the dialog)', async () => {
    const { fixture, dialog, button, confirm } = await setup();
    const first = confirm.ask(CLOSING);
    await fixture.whenStable();
    button('Annuler').click();
    await expect(first).resolves.toBe(false);
    await fixture.whenStable();
    expect(dialog.open).toBe(false);

    const second = confirm.ask(CLOSING);
    await fixture.whenStable();
    dialog.close(); // ce que fait le navigateur quand on appuie sur Échap
    await expect(second).resolves.toBe(false);
    expect(confirm.request()).toBeNull();
  });

  it('answers no to a question left open when a new one comes', async () => {
    const { confirm } = await setup();
    const first = confirm.ask(CLOSING);
    const second = confirm.ask({ ...CLOSING, title: 'Déclarer la TVA de cette période ?' });
    await expect(first).resolves.toBe(false);
    expect(confirm.request()?.title).toBe('Déclarer la TVA de cette période ?');
    confirm.answer(true);
    await expect(second).resolves.toBe(true);
  });
});
