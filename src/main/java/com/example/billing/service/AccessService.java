package com.example.billing.service;

import com.example.billing.model.AppRole;
import com.example.billing.model.AppUser;
import com.example.billing.model.Screen;
import com.example.billing.dto.MenuChoice;
import java.util.stream.Collectors;
import com.example.billing.repository.AppRoleRepository;
import com.example.billing.repository.AppUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Logins, roles and which screens they open. */
@Service
public class AccessService implements UserDetailsService, ApplicationRunner {

    private static final String OWNER_NAME = "owner";
    private static final int SHORTEST_PASSWORD = 6;

    private final AppUserRepository userRepository;
    private final AppRoleRepository roleRepository;
    private final String presetPassword;

    public AccessService(AppUserRepository userRepository, AppRoleRepository roleRepository,
                         @Value("${app.owner-password:}") String presetPassword) {
        this.presetPassword = presetPassword;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
    }

    /**
     * A new installation has no owner login until its password is chosen on screen. Tests set one in
     * advance with app.owner-password.
     */
    @Override
    public void run(ApplicationArguments args) {
        if (!hasOwner() && !presetPassword.isBlank()) {
            userRepository.save(new AppUser(OWNER_NAME, presetPassword, true, null));
        }
    }

    public boolean hasOwner() {
        return userRepository.existsByOwnerTrue();
    }

    /** The first owner login of a new installation. */
    @Transactional
    public void createOwner(String password, String again) {
        String chosen = required(password, "Give a password.");
        if (chosen.length() < SHORTEST_PASSWORD) {
            throw new InvalidAccessException("Use at least " + SHORTEST_PASSWORD + " characters.");
        }
        if (again == null || !chosen.equals(again.trim())) {
            throw new InvalidAccessException("The two passwords are not the same.");
        }
        if (hasOwner()) {
            throw new InvalidAccessException("The owner password is already set.");
        }
        userRepository.save(new AppUser(OWNER_NAME, chosen, true, null));
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) {
        AppUser user = userRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new UsernameNotFoundException("No such user"));
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        if (user.isOwner()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_OWNER"));
        } else if (user.getRole() != null) {
            user.getRole().getScreens().forEach(s -> authorities.add(new SimpleGrantedAuthority(s.authority())));
        }
        // {noop}: the stored password is compared as it is
        return new User(user.getUsername(), "{noop}" + user.getPassword(), authorities);
    }

    public List<AppRole> roles() {
        return roleRepository.findAll();
    }

    public List<AppUser> users() {
        return userRepository.findAll();
    }

    /** The shop's screens as its menus show them; a role is given whole menus. */
    public static List<MenuChoice> menus(Collection<Screen> available) {
        return available.stream()
                .filter(screen -> !screen.isOwnerOnly())
                .collect(Collectors.groupingBy(s -> List.of(s.getSection(), s.getMenuLabel()),
                        LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(e -> new MenuChoice(e.getKey().get(0), e.getKey().get(1), e.getValue()))
                .toList();
    }

    /** The chosen screens and the rest of their menus. */
    public static List<Screen> wholeMenus(Collection<Screen> chosen, Collection<Screen> available) {
        return menus(available).stream().filter(menu -> menu.tickedFor(chosen))
                .flatMap(menu -> menu.screens().stream()).toList();
    }

    /** Creates a role (id null) or changes its name and screens. */
    @Transactional
    public void saveRole(Long id, String name, Collection<Screen> screens) {
        String clean = required(name, "Give the role a name.");
        roleRepository.findByNameIgnoreCase(clean).filter(other -> !other.getId().equals(id)).ifPresent(other -> {
            throw new InvalidAccessException("There is already a role called " + clean + ".");
        });
        AppRole role = id == null ? new AppRole() : role(id);
        role.setName(clean);
        role.getScreens().clear();
        role.getScreens().addAll(screens);
        roleRepository.save(role);
    }

    @Transactional
    public void deleteRole(Long id) {
        if (userRepository.existsByRoleId(id)) {
            throw new InvalidAccessException("Users still have this role. Change or remove them first.");
        }
        roleRepository.delete(role(id));
    }

    @Transactional
    public void addUser(String username, String password, Long roleId) {
        String name = required(username, "Give the user a username.");
        if (userRepository.findByUsernameIgnoreCase(name).isPresent()) {
            throw new InvalidAccessException("The username " + name + " is already taken.");
        }
        userRepository.save(new AppUser(name, required(password, "Give the user a password."), false, role(roleId)));
    }

    /** A blank password keeps the current one. The owner's role cannot be set. */
    @Transactional
    public void updateUser(Long id, String password, Long roleId) {
        AppUser user = user(id);
        if (password != null && !password.isBlank()) {
            user.setPassword(password.trim());
        }
        if (!user.isOwner()) {
            user.setRole(role(roleId));
        }
    }

    @Transactional
    public void deleteUser(Long id) {
        AppUser user = user(id);
        if (user.isOwner()) {
            throw new InvalidAccessException("The owner login cannot be removed.");
        }
        userRepository.delete(user);
    }

    private AppRole role(Long id) {
        if (id == null) {
            throw new InvalidAccessException("Choose a role.");
        }
        return roleRepository.findById(id).orElseThrow(() -> new InvalidAccessException("That role no longer exists."));
    }

    private AppUser user(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new InvalidAccessException("That user no longer exists."));
    }

    private static String required(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new InvalidAccessException(message);
        }
        return value.trim();
    }
}
