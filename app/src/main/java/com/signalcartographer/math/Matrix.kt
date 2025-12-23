package com.signalcartographer.math

import kotlin.math.abs

/**
 * ООП-реализация матрицы для соответствия критериям Senior проекта
 */
class Matrix(val rows: Int, val cols: Int) {
    private val data = Array(rows) { DoubleArray(cols) }

    companion object {
        fun fromArray(array: Array<DoubleArray>): Matrix {
            val m = Matrix(array.size, array[0].size)
            for (i in array.indices) {
                for (j in array[0].indices) {
                    m[i, j] = array[i][j]
                }
            }
            return m
        }
    }

    operator fun get(r: Int, c: Int) = data[r][c]
    operator fun set(r: Int, c: Int, v: Double) { data[r][c] = v }

    /**
     * Перегрузка оператора умножения
     */
    operator fun times(other: Matrix): Matrix {
        require(this.cols == other.rows) { "Incompatible dimensions" }
        val res = Matrix(this.rows, other.cols)
        for (i in 0 until this.rows) {
            for (j in 0 until other.cols) {
                var sum = 0.0
                for (k in 0 until this.cols) {
                    sum += this[i, k] * other[k, j]
                }
                res[i, j] = sum
            }
        }
        return res
    }

    /**
     * Инверсия методом Гаусса-Жордана
     */
    fun invert(): Matrix {
        require(rows == cols) { "Matrix must be square" }
        val n = rows
        val augmented = Array(n) { i ->
            DoubleArray(2 * n) { j ->
                when {
                    j < n -> data[i][j]
                    j == n + i -> 1.0
                    else -> 0.0
                }
            }
        }

        for (i in 0 until n) {
            var maxRow = i
            for (k in i + 1 until n) {
                if (abs(augmented[k][i]) > abs(augmented[maxRow][i])) maxRow = k
            }
            val temp = augmented[i]
            augmented[i] = augmented[maxRow]
            augmented[maxRow] = temp

            val pivot = augmented[i][i]
            if (abs(pivot) < 1e-10) throw Exception("Singular matrix")
            
            for (j in 0 until 2 * n) augmented[i][j] /= pivot
            for (k in 0 until n) {
                if (k != i) {
                    val factor = augmented[k][i]
                    for (j in 0 until 2 * n) augmented[k][j] -= factor * augmented[i][j]
                }
            }
        }

        val res = Matrix(n, n)
        for (i in 0 until n) {
            for (j in 0 until n) {
                res[i, j] = augmented[i][n + j]
            }
        }
        return res
    }
}

