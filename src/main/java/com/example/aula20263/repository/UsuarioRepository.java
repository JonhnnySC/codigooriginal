package com.example.aula20263.repository;

import com.example.aula20263.entities.EnumStatusUsuario;
import com.example.aula20263.entities.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UsuarioRepository extends JpaRepository<Usuario,Long> {
    // fato impoortante, by ou exist, o banco tem que ser única,
    //criamos varios usuarios com string string, deletar os usuarios errados
    boolean existsUsuarioByEmailAndSenha(String email, String senha);

Optional<List<Usuario>> findByStatus(EnumStatusUsuario status);
}
