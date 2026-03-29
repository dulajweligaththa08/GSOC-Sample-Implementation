import React, { useCallback, useRef, useState } from 'react';
import { Button, InlineLoading, InlineNotification, TextInput } from '@carbon/react';
import { useTranslation } from 'react-i18next';
import { navigate, openmrsFetch } from '@openmrs/esm-framework';
import styles from './totp-form.scss';

interface TOTPFormProps {
  /** URL to navigate to after successful validation. Defaults to home. */
  returnUrl?: string;
}

const TOKEN_LENGTH = 6;

export default function TOTPForm({ returnUrl = '${openmrsSpaBase}/' }: TOTPFormProps) {
  const { t } = useTranslation();
  const [token, setToken]     = useState('');
  const [error, setError]     = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const inputRef              = useRef<HTMLInputElement>(null);

  const handleSubmit = useCallback(
    async (e: React.FormEvent) => {
      e.preventDefault();
      if (token.length !== TOKEN_LENGTH) return;

      setLoading(true);
      setError(null);

      try {
        const res = await openmrsFetch('/ws/rest/v1/auth/totp/validate', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ token }),
        });

        if (res.ok) {
          navigate({ to: returnUrl });
        } else {
          const body = await res.json().catch(() => ({}));
          setError(body?.error ?? t('totpInvalidToken', 'Invalid or expired token. Please try again.'));
          setToken('');
          inputRef.current?.focus();
        }
      } catch {
        setError(t('totpNetworkError', 'Network error. Please try again.'));
      } finally {
        setLoading(false);
      }
    },
    [token, returnUrl, t],
  );

  const handleChange = useCallback((e: React.ChangeEvent<HTMLInputElement>) => {
    const val = e.target.value.replace(/\D/g, '').slice(0, TOKEN_LENGTH);
    setToken(val);
    if (error) setError(null);
  }, [error]);

  return (
    <div className={styles.container}>
      <h1 className={styles.title}>{t('totpTitle', 'Two-Factor Authentication')}</h1>
      <p className={styles.subtitle}>
        {t('totpSubtitle', 'Enter the 6-digit code from your authenticator app.')}
      </p>

      {error && (
        <InlineNotification
          kind="error"
          subtitle={error}
          title={t('totpError', 'Authentication failed')}
          lowContrast
        />
      )}

      <form onSubmit={handleSubmit} noValidate>
        <TextInput
          ref={inputRef}
          id="totp-token"
          labelText={t('totpLabel', 'Authentication code')}
          value={token}
          onChange={handleChange}
          inputMode="numeric"
          pattern="\d{6}"
          maxLength={TOKEN_LENGTH}
          autoComplete="one-time-code"
          autoFocus
          disabled={loading}
          invalid={!!error}
        />

        <Button
          type="submit"
          className={styles.submitButton}
          disabled={token.length !== TOKEN_LENGTH || loading}
          renderIcon={loading ? InlineLoading : undefined}
        >
          {loading ? t('totpVerifying', 'Verifying…') : t('totpVerify', 'Verify')}
        </Button>
      </form>
    </div>
  );
}
