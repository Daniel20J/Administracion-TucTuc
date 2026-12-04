import { z } from 'zod';

/** Matches the server policy without trimming or normalizing the credential. */
export const newPasswordSchema = z.string()
  .refine(value => [...value].length >= 12 && value.trim().length > 0, 'Utiliza al menos 12 caracteres')
  .refine(value => new TextEncoder().encode(value).length <= 72, 'Máximo 72 bytes UTF-8');
