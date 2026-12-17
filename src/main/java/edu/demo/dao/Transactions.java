package edu.demo.dao;

import java.util.function.Supplier;

public interface Transactions {
    <T> T read(Supplier<T> action);
    <T> T write(Supplier<T> action);
}
