package com.example.aula20263.controllers;

import com.example.aula20263.dto.AtualizarStatusRequestDto;
import com.example.aula20263.entities.EnumStatusUsuario;
import com.example.aula20263.entities.Usuario;
import com.example.aula20263.repository.UsuarioRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ResourceLoader;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/usuarios")
public class UsuarioController {

    @Autowired
    private UsuarioRepository usuarioRepository;

    @GetMapping
    public ResponseEntity<?> listarTodos(){

        return  ResponseEntity.ok(usuarioRepository.findAll());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Usuario> criar(@RequestBody Usuario usuario){

        var usuarioBanco = usuarioRepository.save(usuario);
        return ResponseEntity.ok(usuarioBanco);

    }

    //é feito para atualizar um campo só
    //void pq só quero atualizar - Acesso / Nome / Retorno /
    @PatchMapping("/{id}/status")
    public ResponseEntity<Void> atualizarStatus(@PathVariable Long id, @RequestBody AtualizarStatusRequestDto statusRequestDto) { // path variable é apenas para idetingicador, sempre requestbody
        //ou traga oq tem no bd, ou retorne nullo
        Usuario usuarioBanco = usuarioRepository.findById(id).orElse(null); // qual o status aggora?
        if (usuarioBanco != null) {
            usuarioBanco.setStatus(statusRequestDto.statusUsuario());
            usuarioRepository.save(usuarioBanco);
            return ResponseEntity.ok().build();
        }
        return ResponseEntity.notFound().build();

    }


    @PutMapping("/{id}")
    public ResponseEntity<Usuario> atualizar(@PathVariable Long id, @RequestBody Usuario usuario) {

        try {

            Usuario usuarioBanco = usuarioRepository.findById(id).orElse(null); // qual o status aggora?
            if (usuarioBanco != null) {
                usuarioBanco.setStatus(usuario.getStatus());
                usuarioBanco.setNome(usuario.getNome());
                usuarioBanco.setEmail(usuario.getEmail());
                usuarioBanco.setSenha(usuario.getSenha());
                usuarioBanco.setCpf(usuario.getCpf());
                usuarioRepository.save(usuarioBanco);
                return ResponseEntity.ok().build();
        }
            return ResponseEntity.notFound().build();
    } catch (RuntimeException e) {
       throw new RuntimeException("Erro ao atualizar o usuário: " + e.getMessage());
    }
    }

    //NAO SE PODE DELETAR NADA DE UM BANDCO DE DAFDOS
    //FILTRO GLOBAL QUE IMPEDE DE EXLUSÃO

    @DeleteMapping("/{id}/exluir")
    public ResponseEntity<Usuario> deletar(@PathVariable Long id) {
        try {
            Usuario usuarioBanco = usuarioRepository.findById(id).orElse(null); // qual o status aggora?
            if (usuarioBanco != null) {
                usuarioBanco.setStatus(EnumStatusUsuario.EXCLUIDO);
                usuarioRepository.delete(usuarioBanco);
                return ResponseEntity.ok().build();
            }
            return ResponseEntity.notFound().build();
        } catch (RuntimeException e) {
            throw new RuntimeException("Erro ao deletar o usuário: " + e.getMessage());
        }
    }



}
