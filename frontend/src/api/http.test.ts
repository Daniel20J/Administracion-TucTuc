import { describe, expect, it, vi } from 'vitest';
import { checkHealth, http } from './http';

describe('Contrato de salud real', () => {
  it('rechaza contenido inesperado aunque HTTP sea exitoso', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: '<html>login</html>' });
    await expect(checkHealth()).rejects.toThrow('no confirmó');
    get.mockRestore();
  });
});
