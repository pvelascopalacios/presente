import { ChangeDetectionStrategy, Component, forwardRef, input, signal } from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { ConsolaIcono } from '../../features/consola/nucleo/consola-icono';

/**
 * Campo de contraseña con ojo para verla y aviso de "Mayúsculas activadas".
 * Se usa como cualquier control: <app-campo-clave formControlName="password" inputId="password" />.
 */
@Component({
  selector: 'app-campo-clave',
  imports: [ConsolaIcono],
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => CampoClave), multi: true }],
  template: `
    <div class="caja">
      <input [id]="inputId()" [type]="ver() ? 'text' : 'password'" [attr.autocomplete]="autocomplete()"
             [attr.aria-invalid]="invalido()" [attr.aria-describedby]="describedby() || null"
             [value]="valor()" [disabled]="deshabilitado()"
             (input)="escribir($event)" (blur)="tocado()" (keydown)="revisarMayus($event)" (keyup)="revisarMayus($event)">
      <button type="button" class="ojo" [attr.aria-label]="ver() ? 'Ocultar contraseña' : 'Mostrar contraseña'"
              [attr.aria-pressed]="ver()" (click)="ver.set(!ver())">
        <app-consola-icono [nombre]="ver() ? 'ojoNo' : 'ojo'" [tamano]="18" />
      </button>
    </div>
    @if (mayus()) {
      <span class="mayus" role="status"><app-consola-icono nombre="arriba" [tamano]="13" /> Mayúsculas activadas</span>
    }
  `,
  styles: [
    `
      :host {
        display: flex;
        flex-direction: column;
        gap: 4px;
      }
      .caja {
        position: relative;
      }
      .caja input {
        width: 100%;
        padding-right: 46px !important;
      }
      .ojo {
        position: absolute;
        top: 50%;
        right: 4px;
        width: 38px;
        height: 38px;
        transform: translateY(-50%);
        border: 0;
        border-radius: 8px;
        background: transparent;
        color: var(--c-texto-suave);
        display: grid;
        place-items: center;
        cursor: pointer;
      }
      .ojo:hover {
        color: var(--c-texto);
      }
      .ojo:focus-visible {
        outline: 2px solid var(--c-nav);
      }
      .mayus {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        color: var(--c-aviso-texto);
        font-size: 12px;
        font-weight: 600;
      }
    `,
  ],
})
export class CampoClave implements ControlValueAccessor {
  readonly inputId = input.required<string>();
  readonly autocomplete = input('current-password');
  readonly invalido = input(false);
  readonly describedby = input('');

  protected readonly ver = signal(false);
  protected readonly mayus = signal(false);
  protected readonly valor = signal('');
  protected readonly deshabilitado = signal(false);

  private alCambiar: (v: string) => void = () => undefined;
  private alTocar: () => void = () => undefined;

  writeValue(v: string | null): void {
    this.valor.set(v ?? '');
  }

  registerOnChange(fn: (v: string) => void): void {
    this.alCambiar = fn;
  }

  registerOnTouched(fn: () => void): void {
    this.alTocar = fn;
  }

  setDisabledState(d: boolean): void {
    this.deshabilitado.set(d);
  }

  protected escribir(e: Event): void {
    const v = (e.target as HTMLInputElement).value;
    this.valor.set(v);
    this.alCambiar(v);
  }

  protected tocado(): void {
    this.mayus.set(false);
    this.alTocar();
  }

  protected revisarMayus(e: KeyboardEvent): void {
    if (typeof e.getModifierState === 'function') {
      this.mayus.set(e.getModifierState('CapsLock'));
    }
  }
}
