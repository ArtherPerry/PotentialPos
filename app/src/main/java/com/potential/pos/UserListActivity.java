package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.Session;
import com.potential.pos.data.UserRepository;
import com.potential.pos.databinding.ActivityUserListBinding;
import com.potential.pos.model.User;
import com.potential.pos.ui.Insets;
import com.potential.pos.ui.UserAdapter;

/** Owner only — lists every user, active or not. Reached from the Inventory menu. */
public class UserListActivity extends AppCompatActivity {

    private ActivityUserListBinding b;
    private UserRepository userRepository;
    private UserAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityUserListBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarListAndFloatingButton(b.getRoot(), b.toolbar, b.userList, b.btnAdd);

        User currentUser = Session.current();
        if (currentUser == null) {
            returnToLogin();
            return;
        }
        if (!currentUser.isOwner()) {
            startActivity(new Intent(this, HubActivity.class));
            finish();
            return;
        }

        userRepository = new UserRepository(this);

        b.toolbar.setNavigationOnClickListener(v -> finish());

        adapter = new UserAdapter(this::openEditor);
        b.userList.setLayoutManager(new LinearLayoutManager(this));
        b.userList.setAdapter(adapter);

        b.btnAdd.setOnClickListener(v -> openEditor(null));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void openEditor(User user) {
        Intent intent = new Intent(this, UserEditActivity.class);
        if (user != null) {
            intent.putExtra(UserEditActivity.EXTRA_USER_ID, user.id);
        }
        startActivity(intent);
    }

    private void refresh() {
        userRepository.list(users -> {
            adapter.submit(users);
            boolean empty = users.isEmpty();
            b.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
            b.userList.setVisibility(empty ? View.GONE : View.VISIBLE);
        }, error -> Snackbar.make(b.getRoot(), R.string.user_list_load_error,
                Snackbar.LENGTH_LONG).show());
    }
}
