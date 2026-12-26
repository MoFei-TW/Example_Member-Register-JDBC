package com.example.demo.common.repository;

import java.util.List;
import java.util.Optional;

public interface DAO<T, ID> {

    String insert(T entity);

    Optional<T> findById(ID id);

    List<T> findAll();

    long count();

    String update(T entity);

    String deleteById(ID id);
}
