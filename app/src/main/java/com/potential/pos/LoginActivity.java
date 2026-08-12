package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import androidx.appcompat.app.AppCompatActivity;

import com.potential.pos.data.Session;
import com.potential.pos.data.UserRepository;
import com.potential.pos.databinding.ActivityLoginBinding;
import com.potential.pos.model.User;
import com.potential.pos.ui.Insets;

public class LoginActivity extends AppCompatActivity {

    private ActivityLoginBinding b;
    private UserRepository userRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyHeroAndScrollable(b.getRoot(), b.heroText, b.cardContent);

        userRepository = new UserRepository(this);

        b.getRoot().setVisibility(View.INVISIBLE);
        userRepository.countUsers(count -> {
            if (count == 0) {
                startActivity(new Intent(this, SetupActivity.class));
                finish();
            } else {
                b.getRoot().setVisibility(View.VISIBLE);
            }
        }, error -> b.getRoot().setVisibility(View.VISIBLE));

        b.btnLogin.setOnClickListener(v -> attemptLogin());

        b.inputPassword.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptLogin();
                return true;
            }
            return false;
        });
        b.btnTogglePassword.setOnClickListener(v -> {
            boolean hidden = b.inputPassword.getInputType()
                    == (android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            b.inputPassword.setInputType(hidden
                    ? android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    : android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            b.inputPassword.setSelection(b.inputPassword.getText().length());
        });
    }

    private void attemptLogin() {
        String username = b.inputUsername.getText() == null
                ? "" : b.inputUsername.getText().toString();
        String password = b.inputPassword.getText() == null
                ? "" : b.inputPassword.getText().toString();

        b.btnLogin.setEnabled(false);
        userRepository.authenticate(username, password, user -> {
            b.btnLogin.setEnabled(true);
            if (user == null) {
                // Deliberately vague: naming which field was wrong tells an
                // attacker which usernames exist.
                b.errorMessage.setText(R.string.login_error_credentials);
                b.errorMessage.setVisibility(View.VISIBLE);
                b.inputPassword.setText("");
                return;
            }

            b.errorMessage.setVisibility(View.GONE);
            Session.login(user);
            startActivity(new Intent(this, HubActivity.class));
            finish();
        }, error -> {
            b.btnLogin.setEnabled(true);
            b.errorMessage.setText(R.string.login_error_credentials);
            b.errorMessage.setVisibility(View.VISIBLE);
            b.inputPassword.setText("");
        });
    }
}