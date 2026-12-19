package com.beemdevelopment.aegis.ui.tasks;

import android.content.Context;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.crypto.CryptoUtils;
import com.beemdevelopment.aegis.crypto.SCryptParameters;
import com.beemdevelopment.aegis.ui.dialogs.Dialogs;
import com.beemdevelopment.aegis.vault.slots.PasswordSlot;

import java.util.Arrays;

import javax.crypto.SecretKey;

public class KeyDerivationTask extends ProgressDialogTask<KeyDerivationTask.Params, KeyDerivationTask.Result> {
    private final Context _context;
    private final Callback _cb;

    public KeyDerivationTask(Context context, Callback cb) {
        super(context, context.getString(R.string.encrypting_vault));
        _context = context;
        _cb = cb;
    }

    @Override
    protected Result doInBackground(KeyDerivationTask.Params... args) {
        setPriority();

        Params params = args[0];
        SCryptParameters scryptParams = CryptoUtils.createNewSCryptParameters();
        return deriveKey(params.getSlot(), params.getPassword(), scryptParams);
    }

    public static Result deriveKey(PasswordSlot slot, char[] password, SCryptParameters scryptParams) {
        try {
            SecretKey key = slot.deriveKey(password, scryptParams);
            return new Result(slot, key);
        } catch (OutOfMemoryError e) {
            return new Result(slot, null, e);
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
        }
    }

    @Override
    protected void onPostExecute(Result result) {
        super.onPostExecute(result);
        if (result.getError() != null) {
            Dialogs.showErrorDialog(_context, R.string.enable_encryption_error, result.getError().toString());
            _cb.onException(result.getError());
            return;
        }
        _cb.onTaskFinished(result.getSlot(), result.getKey());
    }

    public static class Params {
        private PasswordSlot _slot;
        private char[] _password;

        public Params(PasswordSlot slot, char[] password) {
            _slot = slot;
            _password = password;
        }

        public PasswordSlot getSlot() {
            return _slot;
        }

        public char[] getPassword() {
            return _password;
        }
    }

    public static class Result {
        private final PasswordSlot _slot;
        private final SecretKey _key;
        private final Throwable _error;

        public Result(PasswordSlot slot, SecretKey key) {
            this(slot, key, null);
        }

        public Result(PasswordSlot slot, SecretKey key, Throwable error) {
            _slot = slot;
            _key = key;
            _error = error;
        }

        public PasswordSlot getSlot() {
            return _slot;
        }

        public SecretKey getKey() {
            return _key;
        }

        public Throwable getError() {
            return _error;
        }
    }

    public interface Callback {
        void onTaskFinished(PasswordSlot slot, SecretKey key);

        default void onException(Throwable error) {
        }
    }
}
