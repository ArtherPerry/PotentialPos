package com.potential.pos.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.potential.pos.data.dao.UserDao;
import com.potential.pos.data.entity.UserEntity;
import com.potential.pos.model.User;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Exercises {@link UserRepository}'s package-private construction/validation logic — the
 * business rules (duplicate usernames, the last-active-owner protections, password hashing)
 * this feature depends on. Runs against a plain in-memory Room database, the same way
 * {@code SaleDaoTest} does, so no executor, no SQLCipher/Keystore.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class UserRepositoryTest {

    private PotentialDatabase database;
    private UserDao userDao;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, PotentialDatabase.class)
                .allowMainThreadQueries()
                .build();
        userDao = database.userDao();
    }

    @After
    public void tearDown() {
        database.close();
    }

    @Test
    public void create_storesAHashNeverThePlaintext() {
        User created = UserRepository.create(userDao, "cashier", "Ma Thida", User.Role.STAFF,
                "correct horse");

        UserEntity stored = userDao.findByUsername("cashier");
        assertNotEquals("correct horse", stored.passwordHash);
        assertFalse(stored.passwordHash.contains("correct horse"));
        assertTrue(stored.passwordHash.length() > 0);

        // The hash still has to actually work, not just be different from the plaintext.
        User authenticated = UserRepository.authenticate(userDao, "cashier", "correct horse");
        assertEquals(created.id, authenticated.id);
    }

    @Test
    public void create_duplicateUsername_rejectedCaseInsensitively() {
        UserRepository.create(userDao, "cashier", "Ma Thida", User.Role.STAFF, "password1");

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> UserRepository.create(userDao, "CASHIER", "Someone Else", User.Role.STAFF,
                        "password2"));
        assertTrue("message should name the conflicting username: " + thrown.getMessage(),
                thrown.getMessage().contains("cashier"));

        // Whitespace variants of the same name are the same collision too.
        assertThrows(IllegalStateException.class,
                () -> UserRepository.create(userDao, "  Cashier  ", "Yet Another", User.Role.STAFF,
                        "password3"));
    }

    @Test
    public void setActive_lastActiveOwner_cannotBeDeactivated() {
        User owner = UserRepository.create(userDao, "owner", "The Owner", User.Role.OWNER,
                "ownerpass1");
        User staff = UserRepository.create(userDao, "staff", "A Cashier", User.Role.STAFF,
                "staffpass1");

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> UserRepository.setActive(userDao, owner.id, false, staff.id));
        assertTrue(thrown.getMessage().contains("last active owner"));
        assertTrue(userDao.findById(owner.id).active);
    }

    @Test
    public void setActive_ownerIsNotTheLastOne_deactivationSucceeds() {
        User owner1 = UserRepository.create(userDao, "owner1", "First Owner", User.Role.OWNER,
                "ownerpass1");
        User owner2 = UserRepository.create(userDao, "owner2", "Second Owner", User.Role.OWNER,
                "ownerpass2");

        UserRepository.setActive(userDao, owner1.id, false, owner2.id);

        assertFalse(userDao.findById(owner1.id).active);
        assertTrue(userDao.findById(owner2.id).active);
    }

    @Test
    public void setActive_cannotDeactivateTheAccountYouAreLoggedInAs() {
        User staff = UserRepository.create(userDao, "staff", "A Cashier", User.Role.STAFF,
                "staffpass1");

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> UserRepository.setActive(userDao, staff.id, false, staff.id));
        assertTrue(thrown.getMessage().contains("logged in as"));
        assertTrue(userDao.findById(staff.id).active);
    }

    @Test
    public void update_lastActiveOwner_cannotBeDemotedToStaff() {
        User owner = UserRepository.create(userDao, "owner", "The Owner", User.Role.OWNER,
                "ownerpass1");

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> UserRepository.update(userDao, owner.id, "The Owner", User.Role.STAFF));
        assertTrue(thrown.getMessage().contains("last active owner"));
        assertEquals(UserEntity.ROLE_OWNER, userDao.findById(owner.id).role);
    }

    @Test
    public void update_ownerIsNotTheLastOne_demotionSucceeds() {
        User owner1 = UserRepository.create(userDao, "owner1", "First Owner", User.Role.OWNER,
                "ownerpass1");
        UserRepository.create(userDao, "owner2", "Second Owner", User.Role.OWNER, "ownerpass2");

        User updated = UserRepository.update(userDao, owner1.id, "First Owner", User.Role.STAFF);

        assertEquals(User.Role.STAFF, updated.role);
        assertEquals(UserEntity.ROLE_STAFF, userDao.findById(owner1.id).role);
    }

    @Test
    public void update_editsDisplayNameAndRole_usernameUnaffected() {
        User staff = UserRepository.create(userDao, "staff", "A Cashier", User.Role.STAFF,
                "staffpass1");

        User updated = UserRepository.update(userDao, staff.id, "Renamed Cashier", User.Role.OWNER);

        assertEquals("Renamed Cashier", updated.displayName);
        assertEquals(User.Role.OWNER, updated.role);
        assertEquals("staff", userDao.findById(staff.id).username);
    }

    @Test
    public void changePassword_changesTheHashAndTheOldPasswordStopsWorking() {
        User user = UserRepository.create(userDao, "cashier", "Ma Thida", User.Role.STAFF,
                "oldpassword");

        UserRepository.changePassword(userDao, user.id, "newpassword");

        assertNull(UserRepository.authenticate(userDao, "cashier", "oldpassword"));
        User authenticated = UserRepository.authenticate(userDao, "cashier", "newpassword");
        assertEquals(user.id, authenticated.id);
    }

    @Test
    public void authenticate_deactivatedUser_cannotAuthenticate() {
        User owner = UserRepository.create(userDao, "owner", "The Owner", User.Role.OWNER,
                "ownerpass1");
        User staff = UserRepository.create(userDao, "staff", "A Cashier", User.Role.STAFF,
                "staffpass1");

        UserRepository.setActive(userDao, staff.id, false, owner.id);

        assertNull(UserRepository.authenticate(userDao, "staff", "staffpass1"));
    }
}
