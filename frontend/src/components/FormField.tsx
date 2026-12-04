import { useId, type InputHTMLAttributes } from 'react';

export interface FormFieldProps extends InputHTMLAttributes<HTMLInputElement> {
  label: string;
  hint?: string;
  error?: string;
}

export function FormField({
  label,
  hint,
  error,
  id,
  className = '',
  'aria-describedby': describedBy,
  'aria-invalid': invalid,
  ...inputProps
}: FormFieldProps) {
  const generatedId = useId();
  const inputId = id ?? generatedId;
  const hintId = `${inputId}-hint`;
  const errorId = `${inputId}-error`;
  const descriptions = [describedBy, hint ? hintId : '', error ? errorId : ''].filter(Boolean).join(' ');

  return (
    <div className="tt-field">
      <label className="tt-field__label" htmlFor={inputId}>
        {`${label}${inputProps.required ? ' (obligatorio)' : ''}`}
      </label>
      <input
        {...inputProps}
        id={inputId}
        className={`tt-field__input ${className}`.trim()}
        aria-describedby={descriptions || undefined}
        aria-invalid={error ? true : invalid}
      />
      {hint ? <p id={hintId} className="tt-field__hint">{hint}</p> : null}
      {error ? <p id={errorId} className="tt-field__error">{error}</p> : null}
    </div>
  );
}
