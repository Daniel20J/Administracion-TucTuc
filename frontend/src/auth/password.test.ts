import { describe, expect, it } from 'vitest';
import { newPasswordSchema } from './password';

describe('Política de contraseña compartida con backend', () => {
  it('exige 12 puntos de código, aunque 6 emojis ocupen 12 unidades UTF-16', () => {
    expect(newPasswordSchema.safeParse('a'.repeat(11)).success).toBe(false);
    expect(newPasswordSchema.safeParse('a'.repeat(12)).success).toBe(true);
    expect(newPasswordSchema.safeParse('😀'.repeat(6)).success).toBe(false);
    expect(newPasswordSchema.safeParse('😀'.repeat(12)).success).toBe(true);
  });
  it('limita bytes UTF-8 sin confundirlos con la cantidad de caracteres', () => {
    expect(newPasswordSchema.safeParse('é'.repeat(36)).success).toBe(true);
    expect(newPasswordSchema.safeParse('é'.repeat(37)).success).toBe(false);
    expect(newPasswordSchema.safeParse('😀'.repeat(18)).success).toBe(true);
    expect(newPasswordSchema.safeParse('😀'.repeat(19)).success).toBe(false);
  });
  it('rechaza contenido vacío y conserva los espacios de una credencial válida', () => {
    expect(newPasswordSchema.safeParse(' '.repeat(12)).success).toBe(false);
    expect(newPasswordSchema.parse(' 1234567890 ')).toBe(' 1234567890 ');
  });
});
